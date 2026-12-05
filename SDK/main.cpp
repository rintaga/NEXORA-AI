// =============================================================================
//  Volumetric Light HD  -  plugin AML untuk GTA San Andreas Android (armv7)
//  Preset: HIGH (tanpa file config, semua nilai ada di namespace HIGH di bawah)
//
//  Fitur:
//   1. God rays screen-space (radial blur 32 sample, jitter anti-banding)
//   2. Posisi matahari asli dari game (CCoronas::SunScreenX/Y)
//   3. Warna sinar mengikuti tinggi matahari (oranye fajar/senja -> putih siang)
//   4. Intensitas mengikuti cuaca (tabel per weather ID + interpolasi Old/New)
//   5. Kabut / awan / jalan basah ikut mengurangi sinar dan menambah haze
//   6. Mati otomatis di interior, bawah air, dan fade di terowongan
//   7. Fade saat kamera membelakangi matahari / matahari keluar layar
//   8. Bloom (bright-pass + gaussian blur 2 iterasi, half-res)
//   9. Lens flare (ghost + halo + chromatic shift) dari hasil bloom
//  10. Sun glow + haze hangat di sekitar matahari
//  11. Dither anti color-banding (framebuffer game RGB565/RGBA)
//  12. Transisi intensitas halus (tidak ada pop saat masuk/keluar)
//  13. Save/restore state GL penuh agar tidak merusak renderer game
//  14. Auto-disable bila shader/FBO gagal dibuat (game tetap jalan normal)
// =============================================================================
#include <amlmod.h>
#include <logger.h>
#include <GLES2/gl2.h>
#include <math.h>
#include <string.h>
#include <stdint.h>
#include <time.h>

MYMOD(net.gtasa.volumetriclight, VolumetricLight, 2.0, xeziez)

// ----------------------------------------------------------------------------
//  PRESET HIGH (ubah di sini lalu build ulang bila mau)
// ----------------------------------------------------------------------------
namespace HIGH
{
    constexpr int   DOWNSCALE       = 2;      // half-res untuk semua pass
    constexpr int   RAY_SAMPLES     = 32;   // harus sama dengan HIGH_RAY_SAMPLES
    constexpr float RAY_DENSITY     = 0.96f;  // panjang sapuan ray (0..1)
    constexpr float RAY_DECAY       = 0.965f;
    constexpr float RAY_WEIGHT      = 1.15f;
    constexpr float RAY_INTENSITY   = 0.85f;
    constexpr float THRESHOLD       = 0.60f;  // bright-pass
    constexpr float BLOOM_INTENSITY = 0.30f;
    constexpr int   BLOOM_PASSES    = 2;
    constexpr float FLARE_INTENSITY = 0.45f;
    constexpr float GLOW_INTENSITY  = 0.55f;
    constexpr float HAZE_INTENSITY  = 0.22f;
    constexpr float FADE_SPEED      = 3.5f;   // makin besar = transisi makin cepat
}

// ----------------------------------------------------------------------------
//  Pointer ke data game
// ----------------------------------------------------------------------------
static uintptr_t pGTASA = 0;
static void*     hGTASA = nullptr;

static float*    pSunScreenX = nullptr;   // CCoronas::SunScreenX
static float*    pSunScreenY = nullptr;   // CCoronas::SunScreenY
static float*    pSunDir     = nullptr;   // CTimeCycle::m_vecDirnLightToSun (CVector)
static uint8_t*  pClockHour  = nullptr;   // CClock::ms_nGameClockHours
static uint8_t*  pClockMin   = nullptr;   // CClock::ms_nGameClockMinutes
static int16_t*  pOldWeather = nullptr;   // CWeather::OldWeatherType
static int16_t*  pNewWeather = nullptr;   // CWeather::NewWeatherType
static float*    pWeatherInterp = nullptr;// CWeather::InterpolationValue
static float*    pFoggyness  = nullptr;   // CWeather::Foggyness
static float*    pCloud      = nullptr;   // CWeather::CloudCoverage
static float*    pWetRoads   = nullptr;   // CWeather::WetRoads
static float*    pUnderwater = nullptr;   // CWeather::UnderWaterness
static float*    pTunnel     = nullptr;   // CWeather::InTunnelness
static uint32_t* pCurrArea   = nullptr;   // CGame::currArea (0 = di luar ruangan)
static uint8_t*  pTheCamera  = nullptr;   // TheCamera
static uint8_t*  pRsGlobal   = nullptr;   // RsGlobal

static bool gDisabled = false;

// ----------------------------------------------------------------------------
//  Util
// ----------------------------------------------------------------------------
static inline float Clamp01(float x) { return x < 0.f ? 0.f : (x > 1.f ? 1.f : x); }
static inline float Lerp(float a, float b, float t) { return a + (b - a) * t; }
static inline float SmoothStep(float e0, float e1, float x)
{
    float t = Clamp01((x - e0) / (e1 - e0));
    return t * t * (3.f - 2.f * t);
}
static inline bool Finite(float x) { return x == x && fabsf(x) < 1e8f; }
static inline float SafeF(const float* p, float def)
{
    if(!p) return def;
    float v = *p;
    return Finite(v) ? v : def;
}

static double NowSeconds()
{
    timespec ts; clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double)ts.tv_sec + (double)ts.tv_nsec * 1e-9;
}

// ----------------------------------------------------------------------------
//  Tabel cuaca (index = weather ID GTA SA)
//  ray  : pengali kekuatan god rays
//  haze : pengali kabut cahaya hangat
// ----------------------------------------------------------------------------
static const float kWeatherRay[24] = {
    1.00f, 0.95f, 0.80f, 0.70f, 0.35f, 0.95f, 1.00f, 0.35f,   //  0-7  LA, SF
    0.12f, 0.25f, 1.00f, 1.00f, 0.35f, 1.00f, 0.95f, 0.35f,   //  8-15 SF hujan/kabut, Vegas, Countryside
    0.12f, 1.00f, 0.95f, 0.15f, 0.00f, 0.80f, 0.80f, 0.80f    // 16-23 Desert, sandstorm, underwater, extra
};
static const float kWeatherHaze[24] = {
    0.60f, 0.70f, 1.20f, 1.30f, 0.90f, 0.70f, 0.60f, 0.90f,
    1.10f, 1.80f, 0.60f, 0.50f, 0.90f, 0.60f, 0.70f, 0.90f,
    1.10f, 0.80f, 0.90f, 2.00f, 0.00f, 0.80f, 0.80f, 0.80f
};
static inline int WIdx(int16_t id) { return (id < 0 || id > 23) ? 21 : (int)id; }

// ----------------------------------------------------------------------------
//  Shader
// ----------------------------------------------------------------------------
#define HIGH_RAY_SAMPLES 32
#define STR2(x) #x
#define STR(x) STR2(x)

static const char* VS_SRC =
"attribute vec2 aPos;"
"varying vec2 vUV;"
"void main(){ vUV = aPos * 0.5 + 0.5; gl_Position = vec4(aPos, 0.0, 1.0); }";

// 1) bright pass + downsample 4 tap
static const char* FS_BRIGHT =
"precision mediump float;"
"uniform sampler2D uTex; uniform vec2 uTexel; uniform float uThreshold;"
"varying vec2 vUV;"
"void main(){"
" vec3 c = texture2D(uTex, vUV + vec2(-0.5,-0.5)*uTexel).rgb"
"        + texture2D(uTex, vUV + vec2( 0.5,-0.5)*uTexel).rgb"
"        + texture2D(uTex, vUV + vec2(-0.5, 0.5)*uTexel).rgb"
"        + texture2D(uTex, vUV + vec2( 0.5, 0.5)*uTexel).rgb;"
" c *= 0.25;"
" float l = dot(c, vec3(0.299, 0.587, 0.114));"
" float k = smoothstep(uThreshold, uThreshold + 0.25, l);"
" gl_FragColor = vec4(c * k, 1.0);"
"}";

// 2) radial blur (god rays)
static const char* FS_RAYS =
"#ifdef GL_FRAGMENT_PRECISION_HIGH\n precision highp float;\n#else\n precision mediump float;\n#endif\n"
"#define SAMPLES " STR(HIGH_RAY_SAMPLES) "\n"
"uniform sampler2D uTex; uniform vec2 uSun;"
"uniform float uDensity; uniform float uDecay; uniform float uWeight; uniform float uSeed;"
"varying vec2 vUV;"
"float hash(vec2 p){ return fract(sin(dot(p, vec2(12.9898, 78.233)) + uSeed) * 43758.5453); }"
"void main(){"
" vec2 delta = (vUV - uSun) * (uDensity / float(SAMPLES));"
" vec2 uv = vUV - delta * hash(vUV * 517.0);"
" float decay = 1.0; vec3 acc = vec3(0.0);"
" for(int i = 0; i < SAMPLES; i++){"
"  uv -= delta;"
"  acc += texture2D(uTex, clamp(uv, 0.002, 0.998)).rgb * decay;"
"  decay *= uDecay;"
" }"
" gl_FragColor = vec4(acc * (uWeight / float(SAMPLES)), 1.0);"
"}";

// 3) gaussian blur 9 tap (satu arah)
static const char* FS_BLUR =
"precision mediump float;"
"uniform sampler2D uTex; uniform vec2 uDir;"
"varying vec2 vUV;"
"void main(){"
" vec3 c = texture2D(uTex, vUV).rgb * 0.2270270270;"
" c += texture2D(uTex, vUV + uDir * 1.3846153846).rgb * 0.3162162162;"
" c += texture2D(uTex, vUV - uDir * 1.3846153846).rgb * 0.3162162162;"
" c += texture2D(uTex, vUV + uDir * 3.2307692308).rgb * 0.0702702703;"
" c += texture2D(uTex, vUV - uDir * 3.2307692308).rgb * 0.0702702703;"
" gl_FragColor = vec4(c, 1.0);"
"}";

// 4) composite: rays + bloom + flare + glow + haze + dither
static const char* FS_COMPOSITE =
"#ifdef GL_FRAGMENT_PRECISION_HIGH\n precision highp float;\n#else\n precision mediump float;\n#endif\n"
"uniform sampler2D uRays; uniform sampler2D uBloom;"
"uniform vec3 uSunColor; uniform vec2 uSun; uniform float uAspect;"
"uniform float uRayInt; uniform float uBloomInt; uniform float uFlareInt;"
"uniform float uGlowInt; uniform float uHazeInt;"
"varying vec2 vUV;"
"float hash(vec2 p){ return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }"
"vec3 ghostSample(vec2 uv){"
" float r = texture2D(uBloom, uv + vec2(0.004, 0.0)).r;"
" float g = texture2D(uBloom, uv).g;"
" float b = texture2D(uBloom, uv - vec2(0.004, 0.0)).b;"
" return vec3(r, g, b);"
"}"
"void main(){"
" vec3 rays  = texture2D(uRays,  vUV).rgb * uSunColor * uRayInt;"
" vec3 bloom = texture2D(uBloom, vUV).rgb * uBloomInt;"
// lens flare (ghost sepanjang garis ke tengah layar + halo)
" vec2 flip = vec2(1.0) - vUV;"
" vec2 gv = (vec2(0.5) - flip) * 0.38;"
" vec3 flare = vec3(0.0);"
" for(int i = 0; i < 4; i++){"
"  vec2 off = fract(flip + gv * float(i));"
"  float w = pow(1.0 - length(vec2(0.5) - off) / 0.7071, 3.0);"
"  flare += ghostSample(off) * w;"
" }"
" vec2 hv = normalize(vec2(0.5) - flip + 1e-4) * 0.42;"
" float hw = pow(1.0 - length(vec2(0.5) - fract(flip + hv)) / 0.7071, 6.0);"
" flare += ghostSample(fract(flip + hv)) * hw * 1.4;"
" flare *= uSunColor * uFlareInt;"
// glow & haze di sekitar matahari
" vec2 d = (vUV - uSun) * vec2(uAspect, 1.0);"
" float r = length(d);"
" vec3 glow = uSunColor * (exp(-r * 7.0) * 0.55 + exp(-r * 2.4) * 0.22) * uGlowInt;"
" vec3 haze = uSunColor * exp(-r * 1.15) * uHazeInt;"
" vec3 outc = rays + bloom + flare + glow + haze;"
" outc += (hash(gl_FragCoord.xy) - 0.5) / 255.0;"
" gl_FragColor = vec4(clamp(outc, 0.0, 1.0), 1.0);"
"}";

// ----------------------------------------------------------------------------
//  Objek GL
// ----------------------------------------------------------------------------
struct Prog
{
    GLuint id = 0;
    GLint  loc[12];
    bool   Build(const char* fs, const char* const* names, int n);
    GLint  U(int i) const { return loc[i]; }
};

static GLuint CompileShader(GLenum type, const char* src)
{
    GLuint s = glCreateShader(type);
    glShaderSource(s, 1, &src, nullptr);
    glCompileShader(s);
    GLint ok = 0; glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if(!ok)
    {
        char log[512]; GLsizei len = 0;
        glGetShaderInfoLog(s, sizeof(log) - 1, &len, log); log[len] = 0;
        logger->Error("Shader gagal: %s", log);
        glDeleteShader(s);
        return 0;
    }
    return s;
}

bool Prog::Build(const char* fs, const char* const* names, int n)
{
    GLuint v = CompileShader(GL_VERTEX_SHADER, VS_SRC);
    GLuint f = CompileShader(GL_FRAGMENT_SHADER, fs);
    if(!v || !f) return false;
    id = glCreateProgram();
    glAttachShader(id, v); glAttachShader(id, f);
    glBindAttribLocation(id, 0, "aPos");
    glLinkProgram(id);
    glDeleteShader(v); glDeleteShader(f);
    GLint ok = 0; glGetProgramiv(id, GL_LINK_STATUS, &ok);
    if(!ok) { logger->Error("Link program gagal"); return false; }
    for(int i = 0; i < n && i < 12; i++) loc[i] = glGetUniformLocation(id, names[i]);
    return true;
}

struct Target { GLuint tex = 0, fbo = 0; int w = 0, h = 0; };

static Prog   gBright, gRays, gBlur, gComp;
static Target gA, gB, gC;          // half-res: A=bright/bloom, B=rays, C=temp
static GLuint gSceneTex = 0, gVBO = 0;
static int    gSceneW = 0, gSceneH = 0;
static bool   gInit = false;

static bool MakeTarget(Target& t, int w, int h)
{
    if(!t.tex) glGenTextures(1, &t.tex);
    glBindTexture(GL_TEXTURE_2D, t.tex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    if(!t.fbo) glGenFramebuffers(1, &t.fbo);
    glBindFramebuffer(GL_FRAMEBUFFER, t.fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t.tex, 0);
    t.w = w; t.h = h;
    return glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE;
}

static bool InitResources()
{
    static const char* nBright[] = { "uTex", "uTexel", "uThreshold" };
    static const char* nRays[]   = { "uTex", "uSun", "uDensity", "uDecay", "uWeight", "uSeed" };
    static const char* nBlur[]   = { "uTex", "uDir" };
    static const char* nComp[]   = { "uRays", "uBloom", "uSunColor", "uSun", "uAspect",
                                     "uRayInt", "uBloomInt", "uFlareInt", "uGlowInt", "uHazeInt" };
    if(!gBright.Build(FS_BRIGHT, nBright, 3)) return false;
    if(!gRays.Build(FS_RAYS, nRays, 6))       return false;
    if(!gBlur.Build(FS_BLUR, nBlur, 2))       return false;
    if(!gComp.Build(FS_COMPOSITE, nComp, 10)) return false;

    static const float quad[] = { -1,-1, 1,-1, -1,1, 1,1 };
    glGenBuffers(1, &gVBO);
    glBindBuffer(GL_ARRAY_BUFFER, gVBO);
    glBufferData(GL_ARRAY_BUFFER, sizeof(quad), quad, GL_STATIC_DRAW);
    return true;
}

static bool EnsureTargets(int W, int H)
{
    if(gSceneTex && gSceneW == W && gSceneH == H) return true;
    gSceneW = W; gSceneH = H;
    if(!gSceneTex) glGenTextures(1, &gSceneTex);
    glBindTexture(GL_TEXTURE_2D, gSceneTex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB, W, H, 0, GL_RGB, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

    int w = W / HIGH::DOWNSCALE; if(w < 16) w = 16;
    int h = H / HIGH::DOWNSCALE; if(h < 16) h = 16;
    return MakeTarget(gA, w, h) && MakeTarget(gB, w, h) && MakeTarget(gC, w, h);
}

// ----------------------------------------------------------------------------
//  Save / restore state GL (renderer game punya cache state sendiri)
// ----------------------------------------------------------------------------
struct AttribState { GLint en, size, type, norm, stride, buf; void* ptr; };
struct GLState
{
    GLint prog, fbo, activeTex, tex0, tex1, arrBuf, elemBuf, vp[4];
    GLint bSrcRGB, bDstRGB, bSrcA, bDstA, bEqRGB, bEqA;
    GLboolean blend, depth, cull, scissor, stencil, dither, depthMask, cmask[4];
    AttribState a[3];

    void Save()
    {
        glGetIntegerv(GL_CURRENT_PROGRAM, &prog);
        glGetIntegerv(GL_FRAMEBUFFER_BINDING, &fbo);
        glGetIntegerv(GL_ACTIVE_TEXTURE, &activeTex);
        glActiveTexture(GL_TEXTURE0); glGetIntegerv(GL_TEXTURE_BINDING_2D, &tex0);
        glActiveTexture(GL_TEXTURE1); glGetIntegerv(GL_TEXTURE_BINDING_2D, &tex1);
        glActiveTexture(activeTex);
        glGetIntegerv(GL_ARRAY_BUFFER_BINDING, &arrBuf);
        glGetIntegerv(GL_ELEMENT_ARRAY_BUFFER_BINDING, &elemBuf);
        glGetIntegerv(GL_VIEWPORT, vp);
        glGetIntegerv(GL_BLEND_SRC_RGB, &bSrcRGB);
        glGetIntegerv(GL_BLEND_DST_RGB, &bDstRGB);
        glGetIntegerv(GL_BLEND_SRC_ALPHA, &bSrcA);
        glGetIntegerv(GL_BLEND_DST_ALPHA, &bDstA);
        glGetIntegerv(GL_BLEND_EQUATION_RGB, &bEqRGB);
        glGetIntegerv(GL_BLEND_EQUATION_ALPHA, &bEqA);
        blend = glIsEnabled(GL_BLEND);
        depth = glIsEnabled(GL_DEPTH_TEST);
        cull = glIsEnabled(GL_CULL_FACE);
        scissor = glIsEnabled(GL_SCISSOR_TEST);
        stencil = glIsEnabled(GL_STENCIL_TEST);
        dither = glIsEnabled(GL_DITHER);
        glGetBooleanv(GL_DEPTH_WRITEMASK, &depthMask);
        glGetBooleanv(GL_COLOR_WRITEMASK, cmask);
        for(int i = 0; i < 3; i++)
        {
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_ENABLED, &a[i].en);
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_SIZE, &a[i].size);
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_TYPE, &a[i].type);
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_NORMALIZED, &a[i].norm);
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_STRIDE, &a[i].stride);
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING, &a[i].buf);
            glGetVertexAttribPointerv(i, GL_VERTEX_ATTRIB_ARRAY_POINTER, &a[i].ptr);
        }
    }

    void Restore()
    {
        for(int i = 0; i < 3; i++)
        {
            glBindBuffer(GL_ARRAY_BUFFER, a[i].buf);
            glVertexAttribPointer(i, a[i].size ? a[i].size : 4, a[i].type ? a[i].type : GL_FLOAT,
                                  (GLboolean)a[i].norm, a[i].stride, a[i].ptr);
            if(a[i].en) glEnableVertexAttribArray(i); else glDisableVertexAttribArray(i);
        }
        glBindBuffer(GL_ARRAY_BUFFER, arrBuf);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, elemBuf);
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, tex1);
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, tex0);
        glActiveTexture(activeTex);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glViewport(vp[0], vp[1], vp[2], vp[3]);
        glUseProgram(prog);
        glBlendFuncSeparate(bSrcRGB, bDstRGB, bSrcA, bDstA);
        glBlendEquationSeparate(bEqRGB, bEqA);
        if(blend) glEnable(GL_BLEND); else glDisable(GL_BLEND);
        if(depth) glEnable(GL_DEPTH_TEST); else glDisable(GL_DEPTH_TEST);
        if(cull) glEnable(GL_CULL_FACE); else glDisable(GL_CULL_FACE);
        if(scissor) glEnable(GL_SCISSOR_TEST); else glDisable(GL_SCISSOR_TEST);
        if(stencil) glEnable(GL_STENCIL_TEST); else glDisable(GL_STENCIL_TEST);
        if(dither) glEnable(GL_DITHER); else glDisable(GL_DITHER);
        glDepthMask(depthMask);
        glColorMask(cmask[0], cmask[1], cmask[2], cmask[3]);
    }
};

// ----------------------------------------------------------------------------
//  Logika: hitung posisi, warna, dan kekuatan efek tiap frame
// ----------------------------------------------------------------------------
struct SunInfo
{
    float uvX, uvY;       // posisi matahari di layar (0..1, origin kiri-bawah)
    float r, g, b;        // warna sinar
    float ray, bloom, flare, glow, haze;  // kekuatan akhir
};

static float gSmoothed = 0.f;
static double gLastTime = 0.0;

static bool ReadCameraForward(float out[3])
{
    if(!pTheCamera) return false;
    uint8_t* m = *(uint8_t**)(pTheCamera + 0x14);      // CPlaceable::m_matrix
    if(!m || ((uintptr_t)m & 3)) return false;
    const float* at = (const float*)(m + 0x20);        // CMatrix::at
    float len = sqrtf(at[0]*at[0] + at[1]*at[1] + at[2]*at[2]);
    if(!Finite(len) || len < 0.9f || len > 1.1f) return false;
    out[0] = at[0] / len; out[1] = at[1] / len; out[2] = at[2] / len;
    return true;
}

static bool ComputeSun(SunInfo& s, int W, int H)
{
    if(!pSunScreenX || !pSunScreenY || !pSunDir) return false;

    // --- kondisi dunia ------------------------------------------------------
    if(pCurrArea && *pCurrArea != 0) return false;                   // interior
    float under = SafeF(pUnderwater, 0.f);
    if(under > 0.05f) return false;                                  // bawah air
    float tunnel = Clamp01(SafeF(pTunnel, 0.f));

    // --- posisi matahari ----------------------------------------------------
    float sw = (float)W, sh = (float)H;
    if(pRsGlobal)
    {
        int rw = *(int*)(pRsGlobal + 0x4), rh = *(int*)(pRsGlobal + 0x8);
        if(rw > 100 && rw < 10000 && rh > 100 && rh < 10000) { sw = (float)rw; sh = (float)rh; }
    }
    float sx = SafeF(pSunScreenX, -10000.f) / sw;
    float sy = SafeF(pSunScreenY, -10000.f) / sh;
    s.uvX = sx;
    s.uvY = 1.f - sy;                                                // GL origin bawah

    // --- tinggi matahari -> warna & kekuatan --------------------------------
    float dx = SafeF(pSunDir + 0, 0.f), dy = SafeF(pSunDir + 1, 0.f), dz = SafeF(pSunDir + 2, 0.f);
    float dl = sqrtf(dx*dx + dy*dy + dz*dz);
    float elev;
    if(dl > 0.5f && dl < 1.5f) elev = dz / dl;
    else
    {
        float h = (pClockHour ? (float)*pClockHour : 12.f) + (pClockMin ? (float)*pClockMin / 60.f : 0.f);
        elev = sinf((h - 6.f) / 12.f * 3.14159265f);                 // cadangan dari jam
    }
    float daylight = SmoothStep(-0.10f, 0.10f, elev);                // fajar/senja halus
    if(daylight <= 0.001f) return false;                             // malam
    float low = 1.f - SmoothStep(0.05f, 0.45f, elev);                // 1 = dekat horizon
    s.r = Lerp(1.00f, 1.00f, low);
    s.g = Lerp(0.95f, 0.58f, low);
    s.b = Lerp(0.85f, 0.28f, low);
    float elevBoost = Lerp(1.15f, 0.70f, SmoothStep(0.45f, 0.95f, elev)); // horizon lebih dramatis

    // --- cuaca --------------------------------------------------------------
    float k  = Clamp01(SafeF(pWeatherInterp, 1.f));
    int oi = WIdx(pOldWeather ? *pOldWeather : 0), ni = WIdx(pNewWeather ? *pNewWeather : 0);
    float wRay  = Lerp(kWeatherRay[oi],  kWeatherRay[ni],  k);
    float wHaze = Lerp(kWeatherHaze[oi], kWeatherHaze[ni], k);
    float fog   = Clamp01(SafeF(pFoggyness, 0.f));
    float cloud = Clamp01(SafeF(pCloud, 0.f));
    float wet   = Clamp01(SafeF(pWetRoads, 0.f));
    wRay *= (1.f - 0.55f * cloud) * (1.f - 0.60f * fog) * (1.f - 0.35f * wet);
    wHaze *= (1.f + 0.8f * fog);

    // --- arah kamera & layar -----------------------------------------------
    float facing = 1.f;
    float fwd[3];
    if(ReadCameraForward(fwd) && dl > 0.5f)
        facing = SmoothStep(-0.05f, 0.30f, (dx*fwd[0] + dy*fwd[1] + dz*fwd[2]) / dl);
    float off = fmaxf(fmaxf(-sx, sx - 1.f), fmaxf(-sy, sy - 1.f));   // jarak di luar layar
    float edge = 1.f - SmoothStep(0.0f, 0.55f, off);
    float visible = facing * edge;

    float common = daylight * wRay * (1.f - tunnel * 0.9f);
    s.ray   = HIGH::RAY_INTENSITY   * common * visible * elevBoost;
    s.flare = HIGH::FLARE_INTENSITY * common * visible;
    s.glow  = HIGH::GLOW_INTENSITY  * common * visible;
    s.bloom = HIGH::BLOOM_INTENSITY * daylight * (1.f - tunnel * 0.7f) * (0.6f + 0.4f * wRay);
    s.haze  = HIGH::HAZE_INTENSITY  * daylight * wHaze * (0.35f + 0.65f * visible) * (1.f - tunnel * 0.8f);

    // clamp posisi untuk shader (agar radial blur tidak meledak jauh di luar layar)
    s.uvX = fmaxf(-0.6f, fminf(1.6f, s.uvX));
    s.uvY = fmaxf(-0.6f, fminf(1.6f, s.uvY));
    return true;
}

// ----------------------------------------------------------------------------
//  Render
// ----------------------------------------------------------------------------
static void DrawQuad()
{
    glBindBuffer(GL_ARRAY_BUFFER, gVBO);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 0, nullptr);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
}

static void BindTex(int unit, GLuint tex)
{
    glActiveTexture(GL_TEXTURE0 + unit);
    glBindTexture(GL_TEXTURE_2D, tex);
}

static void Pass(const Target& dst) // set render target half-res
{
    glBindFramebuffer(GL_FRAMEBUFFER, dst.fbo);
    glViewport(0, 0, dst.w, dst.h);
}

static void RenderVolumetric()
{
    GLState st; st.Save();
    int W = st.vp[2], H = st.vp[3];
    if(W < 64 || H < 64) return;

    // target dibuat/ukuran berubah
    if(!gInit)
    {
        if(!InitResources()) { gDisabled = true; logger->Error("Init GL gagal, plugin dimatikan"); st.Restore(); return; }
        gInit = true;
    }
    if(!EnsureTargets(W, H))
    {
        gDisabled = true; logger->Error("FBO tidak lengkap, plugin dimatikan");
        st.Restore(); return;
    }

    // hitung target intensitas
    SunInfo s = {};
    float target = 0.f;
    bool ok = ComputeSun(s, W, H);
    if(ok) target = fmaxf(fmaxf(s.ray, s.glow), fmaxf(s.bloom, s.haze));

    double now = NowSeconds();
    float dt = gLastTime > 0.0 ? (float)(now - gLastTime) : 0.016f;
    gLastTime = now;
    if(dt > 0.25f) dt = 0.25f;
    float a = 1.f - expf(-dt * HIGH::FADE_SPEED);
    gSmoothed = Lerp(gSmoothed, target > 0.f ? 1.f : 0.f, a);   // fade in/out global
    if(!ok || gSmoothed < 0.01f) { st.Restore(); return; }

    float fade = gSmoothed;

    // 0) salin scene
    BindTex(0, gSceneTex);
    glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, st.vp[0], st.vp[1], W, H);

    // state netral
    glDisable(GL_DEPTH_TEST); glDisable(GL_BLEND); glDisable(GL_CULL_FACE);
    glDisable(GL_SCISSOR_TEST); glDisable(GL_STENCIL_TEST);
    glColorMask(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
    glDisableVertexAttribArray(1); glDisableVertexAttribArray(2);

    // 1) bright pass: scene -> A
    Pass(gA);
    glUseProgram(gBright.id);
    BindTex(0, gSceneTex);
    glUniform1i(gBright.U(0), 0);
    glUniform2f(gBright.U(1), 1.f / (float)W, 1.f / (float)H);
    glUniform1f(gBright.U(2), HIGH::THRESHOLD);
    DrawQuad();

    // 2) god rays: A -> B
    Pass(gB);
    glUseProgram(gRays.id);
    BindTex(0, gA.tex);
    glUniform1i(gRays.U(0), 0);
    glUniform2f(gRays.U(1), s.uvX, s.uvY);
    glUniform1f(gRays.U(2), HIGH::RAY_DENSITY);
    glUniform1f(gRays.U(3), HIGH::RAY_DECAY);
    glUniform1f(gRays.U(4), HIGH::RAY_WEIGHT);
    glUniform1f(gRays.U(5), (float)fmod(now, 100.0));
    DrawQuad();

    // 3) bloom blur: A <-> C
    glUseProgram(gBlur.id);
    glUniform1i(gBlur.U(0), 0);
    for(int i = 0; i < HIGH::BLOOM_PASSES; i++)
    {
        Pass(gC); BindTex(0, gA.tex);
        glUniform2f(gBlur.U(1), 1.f / (float)gA.w, 0.f);
        DrawQuad();
        Pass(gA); BindTex(0, gC.tex);
        glUniform2f(gBlur.U(1), 0.f, 1.f / (float)gA.h);
        DrawQuad();
    }

    // 4) composite ke framebuffer game (screen blend: src + dst*(1-src))
    glBindFramebuffer(GL_FRAMEBUFFER, st.fbo);
    glViewport(st.vp[0], st.vp[1], W, H);
    glEnable(GL_BLEND);
    glBlendEquation(GL_FUNC_ADD);
    glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_COLOR);
    glUseProgram(gComp.id);
    BindTex(0, gB.tex); BindTex(1, gA.tex);
    glUniform1i(gComp.U(0), 0);
    glUniform1i(gComp.U(1), 1);
    glUniform3f(gComp.U(2), s.r, s.g, s.b);
    glUniform2f(gComp.U(3), s.uvX, s.uvY);
    glUniform1f(gComp.U(4), (float)W / (float)H);
    glUniform1f(gComp.U(5), 1.f * fade * (s.ray   > 0.f ? s.ray   : 0.f));
    glUniform1f(gComp.U(6), 1.f * fade * s.bloom);
    glUniform1f(gComp.U(7), 1.f * fade * s.flare);
    glUniform1f(gComp.U(8), 1.f * fade * s.glow);
    glUniform1f(gComp.U(9), 1.f * fade * s.haze);
    DrawQuad();

    st.Restore();
}

// ----------------------------------------------------------------------------
//  Hook
// ----------------------------------------------------------------------------
static void (*RenderEffects)() = nullptr;
static void RenderEffects_Hook()
{
    RenderEffects();                 // jalankan efek asli dulu (corona, matahari, dll)
    if(gDisabled) return;
    RenderVolumetric();              // lalu gambar volumetric di atas scene, di bawah HUD
}

template<typename T> static T* Sym(const char* name)
{
    T* p = (T*)aml->GetSym(hGTASA, name);
    if(!p) logger->Error("Simbol tidak ketemu: %s", name);
    return p;
}

extern "C" void OnModLoad()
{
    logger->SetTag("VolumetricLightHD");
    pGTASA = aml->GetLib("libGTASA.so");
    hGTASA = aml->GetLibHandle("libGTASA.so");
    if(!pGTASA || !hGTASA) { logger->Error("libGTASA.so tidak ditemukan"); return; }

    pSunScreenX    = Sym<float>("_ZN8CCoronas10SunScreenXE");
    pSunScreenY    = Sym<float>("_ZN8CCoronas10SunScreenYE");
    pSunDir        = Sym<float>("_ZN10CTimeCycle19m_vecDirnLightToSunE");
    pClockHour     = Sym<uint8_t>("_ZN6CClock18ms_nGameClockHoursE");
    pClockMin      = Sym<uint8_t>("_ZN6CClock20ms_nGameClockMinutesE");
    pOldWeather    = Sym<int16_t>("_ZN8CWeather14OldWeatherTypeE");
    pNewWeather    = Sym<int16_t>("_ZN8CWeather14NewWeatherTypeE");
    pWeatherInterp = Sym<float>("_ZN8CWeather18InterpolationValueE");
    pFoggyness     = Sym<float>("_ZN8CWeather9FoggynessE");
    pCloud         = Sym<float>("_ZN8CWeather13CloudCoverageE");
    pWetRoads      = Sym<float>("_ZN8CWeather8WetRoadsE");
    pUnderwater    = Sym<float>("_ZN8CWeather14UnderWaternessE");
    pTunnel        = Sym<float>("_ZN8CWeather12InTunnelnessE");
    pCurrArea      = Sym<uint32_t>("_ZN5CGame8currAreaE");
    pTheCamera     = Sym<uint8_t>("TheCamera");
    pRsGlobal      = Sym<uint8_t>("RsGlobal");

    void* fn = aml->GetSym(hGTASA, "_Z13RenderEffectsv");
    if(!fn) { logger->Error("RenderEffects tidak ketemu, plugin tidak aktif"); return; }
    aml->Hook(fn, (void*)RenderEffects_Hook, (void**)&RenderEffects);
    logger->Info("Volumetric Light HD aktif (preset HIGH)");
}
