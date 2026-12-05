/*
 * GTABridge sender  (AML-compatible mod for GTA San Andreas Android 2.00, armeabi-v7a)
 *
 * Streams player / camera / nearby vehicles / nearby peds / clock / weather to the Unreal Engine
 * GTABridge plugin as one UDP datagram per tick (30 Hz). Read-only: it never writes game memory
 * and installs no hooks. Everything is resolved by dlsym() on exported symbols of libGTASA.so.
 *
 * Target address: default 127.0.0.1:7777. Override with one line "ip:port" in
 *   /sdcard/GTABridge/target.txt
 * Plain C, no NDK headers beyond stdint/stddef (same style as realistic_night.c).
 */
#include <stdint.h>
#include <stddef.h>
#include "gtabridge_protocol.h"

extern void *dlopen(const char *, int);
extern void *dlsym(void *, const char *);
extern int   pthread_create(unsigned long *, const void *, void *(*)(void *), void *);
extern int   pthread_detach(unsigned long);
extern int   usleep(unsigned);
extern int   socket(int, int, int);
extern long  sendto(int, const void *, unsigned long, int, const void *, unsigned);
extern uint32_t inet_addr(const char *);
extern int   open(const char *, int, ...);
extern long  read(int, void *, unsigned long);
extern int   close(int);
extern float atan2f(float, float);
extern int   __android_log_print(int, const char *, const char *, ...);

#define RTLD_NOW    2
#define RTLD_NOLOAD 4
#define EXPORT __attribute__((visibility("default")))
#define LOG(...) __android_log_print(4, "GTABridge", __VA_ARGS__)

typedef struct { uint16_t family; uint16_t port; uint32_t addr; char zero[8]; } SockAddrIn;

/* ---------------------------------------------------------------- AML ModInfo ---- */
typedef struct { char guid[48], name[48], version[24], author[48]; uint16_t major, minor, revision, build; } ModInfo;
static ModInfo g_info = { "net.gtabridge.sender", "GTA Bridge Sender", "1.0.0", "Claude", 1, 0, 0, 0 };
EXPORT ModInfo *modinfo = &g_info;
EXPORT ModInfo *__GetModInfo(void) { return &g_info; }

/* ---------------------------------------------------------- game symbol table ---- */
typedef void *(*FindPlayerPed_t)(int);
typedef void *(*FindPlayerVehicle_t)(int, int);
typedef float (*FindPlayerSpeed_t)(int);
typedef void *(*GetByHandle_t)(int);

static FindPlayerPed_t     pFindPlayerPed;
static FindPlayerVehicle_t pFindPlayerVehicle;
static GetByHandle_t       pGetPed, pGetVehicle;
static void **ppPedPool, **ppVehPool;
static void *pTheCamera;
static uint8_t *pHours, *pMinutes, *pWeatherOld, *pWeatherNew;
static float   *pWeatherBlend;

static int resolve(void)
{
    void *lib = dlopen("libGTASA.so", RTLD_NOW | RTLD_NOLOAD);
    if (!lib) return 0;
    pFindPlayerPed     = (FindPlayerPed_t)    dlsym(lib, "_Z13FindPlayerPedi");
    pFindPlayerVehicle = (FindPlayerVehicle_t)dlsym(lib, "_Z17FindPlayerVehicleib");
    pGetPed            = (GetByHandle_t)      dlsym(lib, "_ZN6CPools6GetPedEi");
    pGetVehicle        = (GetByHandle_t)      dlsym(lib, "_ZN6CPools10GetVehicleEi");
    ppPedPool          = (void **)dlsym(lib, "_ZN6CPools11ms_pPedPoolE");
    ppVehPool          = (void **)dlsym(lib, "_ZN6CPools15ms_pVehiclePoolE");
    pTheCamera         = dlsym(lib, "TheCamera");
    pHours             = (uint8_t *)dlsym(lib, "_ZN6CClock18ms_nGameClockHoursE");
    pMinutes           = (uint8_t *)dlsym(lib, "_ZN6CClock20ms_nGameClockMinutesE");
    pWeatherOld        = (uint8_t *)dlsym(lib, "_ZN8CWeather14OldWeatherTypeE");
    pWeatherNew        = (uint8_t *)dlsym(lib, "_ZN8CWeather14NewWeatherTypeE");
    pWeatherBlend      = (float *)  dlsym(lib, "_ZN8CWeather18InterpolationValueE");
    return pFindPlayerPed && pGetPed && pGetVehicle && ppPedPool && ppVehPool && pTheCamera &&
           pHours && pMinutes && pWeatherOld && pWeatherNew && pWeatherBlend;
}

/* ------------------------------------------------------------ entity helpers ---- */
/* CEntity (32-bit): +0x04 CSimpleTransform{pos[3],heading}, +0x14 CMatrix* (may be NULL).
 * CMatrix: +0x00 right, +0x10 top(forward), +0x20 at(up), +0x30 pos. */
static int read_xform(void *entity, GTAB_Xform *o)
{
    if (!entity) return 0;
    const uint8_t *e = (const uint8_t *)entity;
    const uint8_t *m = *(const uint8_t *const *)(e + 0x14);
    const float *p, *f, *u;
    static const float defF[3] = {0, 1, 0}, defU[3] = {0, 0, 1};
    if (m) { p = (const float *)(m + 0x30); f = (const float *)(m + 0x10); u = (const float *)(m + 0x20); }
    else   { p = (const float *)(e + 0x04); f = defF; u = defU; }
    for (int i = 0; i < 3; i++) { o->pos[i] = p[i]; o->fwd[i] = f[i]; o->up[i] = u[i]; }
    return 1;
}

/* CPool<T>: +0 objects, +4 byteMap (bit7 = free, low 7 bits = reuse counter), +8 size. */
static int pool_size(void *pool)            { return pool ? *(int *)((uint8_t *)pool + 8) : 0; }
static uint8_t *pool_map(void *pool)        { return *(uint8_t **)((uint8_t *)pool + 4); }

typedef struct { float d2; int handle; } Cand;

/* Collect up to `max` nearest used slots (as pool handles) to `c`; GetXxx(handle) validates the reuse counter. */
static int nearest(void *pool, GetByHandle_t get, const float *c, Cand *out, int max)
{
    int n = pool_size(pool), cnt = 0;
    uint8_t *map = pool_map(pool);
    if (n <= 0 || n > 4096 || !map) return 0;
    for (int i = 0; i < n; i++) {
        if (map[i] & 0x80) continue;
        int h = (i << 8) | (map[i] & 0x7F);
        GTAB_Xform x;
        if (!read_xform(get(h), &x)) continue;
        float dx = x.pos[0] - c[0], dy = x.pos[1] - c[1], dz = x.pos[2] - c[2];
        Cand cd = { dx * dx + dy * dy + dz * dz, h };
        if (cnt < max) out[cnt++] = cd;
        else { int w = 0; for (int k = 1; k < cnt; k++) if (out[k].d2 > out[w].d2) w = k;
               if (cd.d2 < out[w].d2) out[w] = cd; }
    }
    return cnt;
}

/* -------------------------------------------------------------------- sender ---- */
static void load_target(SockAddrIn *sa)
{
    char buf[64] = "127.0.0.1:7777";
    int fd = open("/sdcard/GTABridge/target.txt", 0);
    if (fd >= 0) { long r = read(fd, buf, sizeof(buf) - 1); close(fd); if (r > 0) buf[r] = 0; }
    char ip[40]; int i = 0, port = 7777;
    while (buf[i] && buf[i] != ':' && buf[i] != '\n' && buf[i] != '\r' && i < 39) { ip[i] = buf[i]; i++; }
    ip[i] = 0;
    if (buf[i] == ':') { port = 0; for (i++; buf[i] >= '0' && buf[i] <= '9'; i++) port = port * 10 + (buf[i] - '0'); }
    sa->family = 2; sa->port = (uint16_t)(((port & 0xFF) << 8) | ((port >> 8) & 0xFF));
    sa->addr = inet_addr(ip); for (int k = 0; k < 8; k++) sa->zero[k] = 0;
    LOG("target %s:%d", ip, port);
}

static void *worker(void *arg)
{
    (void)arg;
    for (int tries = 0; tries < 600 && !resolve(); tries++) usleep(500000);
    if (!resolve()) { LOG("could not resolve libGTASA symbols, sender disabled"); return 0; }
    SockAddrIn dst; load_target(&dst);
    int s = socket(2, 2, 0);
    if (s < 0) { LOG("socket() failed"); return 0; }

    static uint8_t pkt[sizeof(GTAB_Header) + sizeof(GTAB_FrameBody) +
                       GTAB_MAX_VEHICLES * sizeof(GTAB_Vehicle) + GTAB_MAX_PEDS * sizeof(GTAB_Ped)];
    uint32_t seq = 0;
    for (;;) {
        usleep(33000);
        void *player = pFindPlayerPed(-1);
        GTAB_Header *h = (GTAB_Header *)pkt;
        GTAB_FrameBody *b = (GTAB_FrameBody *)(pkt + sizeof(*h));
        GTAB_Xform px;
        if (!read_xform(player, &px)) continue;           /* loading screen / no player yet */

        h->magic = GTAB_MAGIC; h->version = GTAB_VERSION; h->type = GTAB_PKT_FRAME; h->seq = seq++; h->timeMs = 0;
        b->player = px;
        if (!read_xform(pTheCamera, &b->camera)) b->camera = px;
        b->speed = 0; b->weatherBlend = *pWeatherBlend;
        b->hour = *pHours; b->minute = *pMinutes; b->weatherOld = *pWeatherOld; b->weatherNew = *pWeatherNew;
        b->playerInVehicle = pFindPlayerVehicle(-1, 0) != 0; b->reserved = 0;

        Cand c[GTAB_MAX_PEDS > GTAB_MAX_VEHICLES ? GTAB_MAX_PEDS : GTAB_MAX_VEHICLES];
        GTAB_Vehicle *v = (GTAB_Vehicle *)(b + 1);
        int nv = nearest(*ppVehPool, pGetVehicle, px.pos, c, GTAB_MAX_VEHICLES), k = 0;
        for (int i = 0; i < nv; i++) {
            GTAB_Xform x; void *e = pGetVehicle(c[i].handle);
            if (!read_xform(e, &x)) continue;
            v[k].id = (uint32_t)c[i].handle; v[k].model = *(uint16_t *)((uint8_t *)e + 0x26); v[k].flags = 0; v[k].x = x; k++;
        }
        b->vehicleCount = (uint8_t)k;
        GTAB_Ped *p = (GTAB_Ped *)(v + k);
        int np = nearest(*ppPedPool, pGetPed, px.pos, c, GTAB_MAX_PEDS); k = 0;
        for (int i = 0; i < np; i++) {
            GTAB_Xform x; void *e = pGetPed(c[i].handle);
            if (!read_xform(e, &x) || e == player) continue;
            p[k].id = (uint32_t)c[i].handle; p[k].model = *(uint16_t *)((uint8_t *)e + 0x26); p[k].flags = 0;
            p[k].pos[0] = x.pos[0]; p[k].pos[1] = x.pos[1]; p[k].pos[2] = x.pos[2];
            p[k].heading = atan2f(-x.fwd[0], x.fwd[1]); k++;
        }
        b->pedCount = (uint8_t)k;
        sendto(s, pkt, (uint8_t *)(p + k) - pkt, 0, &dst, sizeof(dst));
    }
    return 0;
}

static int started;
static void start_worker(void)
{
    unsigned long th;
    if (started) return;
    started = 1;
    if (pthread_create(&th, NULL, worker, NULL) == 0) pthread_detach(th);
}
EXPORT void OnModLoad(void) { start_worker(); }
__attribute__((constructor)) static void gtab_ctor(void) { start_worker(); }
