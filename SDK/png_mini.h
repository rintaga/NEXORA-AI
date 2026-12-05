// png_mini.h - decoder PNG minimal tanpa dependensi (inflate sendiri).
// Mendukung 8-bit, non-interlaced: grayscale, RGB, palette, gray+alpha, RGBA.
// Hasil: RGBA 8-bit (malloc, bebaskan dgn free()).
#pragma once
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <vector>

namespace mpng {

struct St { const uint8_t* in; size_t inlen, incnt; int bitbuf, bitcnt; std::vector<uint8_t>* out; bool err; };
struct Huff { short count[16]; short symbol[288]; };

static int bits(St* s, int need) {
    long val = s->bitbuf;
    while (s->bitcnt < need) {
        if (s->incnt == s->inlen) { s->err = true; return 0; }
        val |= (long)(s->in[s->incnt++]) << s->bitcnt;
        s->bitcnt += 8;
    }
    s->bitbuf = (int)(val >> need);
    s->bitcnt -= need;
    return (int)(val & ((1L << need) - 1));
}
static int decodeSym(St* s, const Huff* h) {
    int code = 0, first = 0, index = 0;
    for (int len = 1; len <= 15; len++) {
        code |= bits(s, 1);
        if (s->err) return -1;
        int count = h->count[len];
        if (code - count < first) return h->symbol[index + (code - first)];
        index += count; first += count; first <<= 1; code <<= 1;
    }
    return -1;
}
static int construct(Huff* h, const short* length, int n) {
    for (int l = 0; l <= 15; l++) h->count[l] = 0;
    for (int sym = 0; sym < n; sym++) h->count[length[sym]]++;
    if (h->count[0] == n) return 0;
    int left = 1;
    for (int l = 1; l <= 15; l++) { left <<= 1; left -= h->count[l]; if (left < 0) return left; }
    short offs[16]; offs[1] = 0;
    for (int l = 1; l < 15; l++) offs[l + 1] = offs[l] + h->count[l];
    for (int sym = 0; sym < n; sym++) if (length[sym] != 0) h->symbol[offs[length[sym]]++] = sym;
    return left;
}
static const short LENS[29] = {3,4,5,6,7,8,9,10,11,13,15,17,19,23,27,31,35,43,51,59,67,83,99,115,131,163,195,227,258};
static const short LEXT[29] = {0,0,0,0,0,0,0,0,1,1,1,1,2,2,2,2,3,3,3,3,4,4,4,4,5,5,5,5,0};
static const short DISTS[30] = {1,2,3,4,5,7,9,13,17,25,33,49,65,97,129,193,257,385,513,769,1025,1537,2049,3073,4097,6145,8193,12289,16385,24577};
static const short DEXT[30] = {0,0,0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7,8,8,9,9,10,10,11,11,12,12,13,13};

static int codes(St* s, const Huff* lc, const Huff* dc) {
    for (;;) {
        int sym = decodeSym(s, lc);
        if (sym < 0) return -1;
        if (sym < 256) s->out->push_back((uint8_t)sym);
        else if (sym == 256) return 0;
        else {
            sym -= 257; if (sym >= 29) return -1;
            int len = LENS[sym] + bits(s, LEXT[sym]);
            int ds = decodeSym(s, dc); if (ds < 0 || ds >= 30) return -1;
            size_t dist = DISTS[ds] + bits(s, DEXT[ds]);
            if (s->err || dist > s->out->size()) return -1;
            size_t st = s->out->size() - dist;
            for (int i = 0; i < len; i++) { uint8_t b = (*s->out)[st + i]; s->out->push_back(b); }
        }
    }
}
static int stored(St* s) {
    s->bitbuf = 0; s->bitcnt = 0;
    if (s->incnt + 4 > s->inlen) return -1;
    unsigned len = s->in[s->incnt++]; len |= (unsigned)s->in[s->incnt++] << 8;
    unsigned nl = s->in[s->incnt++]; nl |= (unsigned)s->in[s->incnt++] << 8;
    if (len != (~nl & 0xffffu)) return -1;
    if (s->incnt + len > s->inlen) return -1;
    while (len--) s->out->push_back(s->in[s->incnt++]);
    return 0;
}
static int fixedBlock(St* s) {
    static bool init = false; static Huff lc, dc;
    if (!init) {
        short l[288]; int i;
        for (i = 0; i < 144; i++) l[i] = 8;
        for (; i < 256; i++) l[i] = 9;
        for (; i < 280; i++) l[i] = 7;
        for (; i < 288; i++) l[i] = 8;
        construct(&lc, l, 288);
        for (i = 0; i < 30; i++) l[i] = 5;
        construct(&dc, l, 30);
        init = true;
    }
    return codes(s, &lc, &dc);
}
static int dynamicBlock(St* s) {
    static const short order[19] = {16,17,18,0,8,7,9,6,10,5,11,4,12,3,13,2,14,1,15};
    short lengths[320]; Huff lc, dc;
    int nlen = bits(s, 5) + 257, ndist = bits(s, 5) + 1, ncode = bits(s, 4) + 4;
    if (s->err || nlen > 286 || ndist > 30) return -1;
    int idx;
    for (idx = 0; idx < ncode; idx++) lengths[order[idx]] = bits(s, 3);
    for (; idx < 19; idx++) lengths[order[idx]] = 0;
    if (construct(&lc, lengths, 19) != 0) return -1;
    idx = 0;
    while (idx < nlen + ndist) {
        int sym = decodeSym(s, &lc); if (sym < 0) return -1;
        if (sym < 16) lengths[idx++] = sym;
        else {
            int len = 0, rep;
            if (sym == 16) { if (idx == 0) return -1; len = lengths[idx - 1]; rep = 3 + bits(s, 2); }
            else if (sym == 17) rep = 3 + bits(s, 3);
            else rep = 11 + bits(s, 7);
            if (idx + rep > nlen + ndist) return -1;
            while (rep--) lengths[idx++] = len;
        }
    }
    if (lengths[256] == 0) return -1;
    int err = construct(&lc, lengths, nlen);
    if (err && (err < 0 || nlen != lc.count[0] + lc.count[1])) return -1;
    err = construct(&dc, lengths + nlen, ndist);
    if (err && (err < 0 || ndist != dc.count[0] + dc.count[1])) return -1;
    return codes(s, &lc, &dc);
}
static bool inflateRaw(const uint8_t* in, size_t n, std::vector<uint8_t>& out) {
    St s{in, n, 0, 0, 0, &out, false};
    int last, type;
    do {
        last = bits(&s, 1); type = bits(&s, 2);
        if (s.err) return false;
        int err = type == 0 ? stored(&s) : type == 1 ? fixedBlock(&s) : type == 2 ? dynamicBlock(&s) : -1;
        if (err) return false;
    } while (!last);
    return true;
}

static uint32_t be32(const uint8_t* p) { return (uint32_t)p[0] << 24 | p[1] << 16 | p[2] << 8 | p[3]; }
static int paeth(int a, int b, int c) {
    int p = a + b - c, pa = abs(p - a), pb = abs(p - b), pc = abs(p - c);
    return (pa <= pb && pa <= pc) ? a : (pb <= pc ? b : c);
}

// Return RGBA (w*h*4) atau nullptr kalau gagal / format tak didukung
static uint8_t* load(const char* path, int* W, int* H) {
    FILE* f = fopen(path, "rb"); if (!f) return nullptr;
    fseek(f, 0, SEEK_END); long sz = ftell(f); fseek(f, 0, SEEK_SET);
    if (sz < 33) { fclose(f); return nullptr; }
    std::vector<uint8_t> d(sz); size_t rd = fread(d.data(), 1, sz, f); fclose(f);
    if (rd != (size_t)sz || memcmp(d.data(), "\x89PNG\r\n\x1a\n", 8)) return nullptr;

    int w = 0, h = 0, depth = 0, ct = 0, inter = 0;
    std::vector<uint8_t> idat, plte, trns;
    size_t pos = 8;
    while (pos + 12 <= (size_t)sz) {
        uint32_t len = be32(&d[pos]); const uint8_t* type = &d[pos + 4]; const uint8_t* dat = &d[pos + 8];
        if (pos + 12 + len > (size_t)sz) break;
        if (!memcmp(type, "IHDR", 4) && len >= 13) { w = be32(dat); h = be32(dat + 4); depth = dat[8]; ct = dat[9]; inter = dat[12]; }
        else if (!memcmp(type, "PLTE", 4)) plte.assign(dat, dat + len);
        else if (!memcmp(type, "tRNS", 4)) trns.assign(dat, dat + len);
        else if (!memcmp(type, "IDAT", 4)) idat.insert(idat.end(), dat, dat + len);
        else if (!memcmp(type, "IEND", 4)) break;
        pos += 12 + len;
    }
    if (w <= 0 || h <= 0 || w > 8192 || h > 8192 || depth != 8 || inter != 0 || idat.size() < 3) return nullptr;
    int bpp = ct == 0 ? 1 : ct == 2 ? 3 : ct == 3 ? 1 : ct == 4 ? 2 : ct == 6 ? 4 : 0;
    if (!bpp) return nullptr;

    std::vector<uint8_t> raw; raw.reserve((size_t)h * (w * bpp + 1));
    if (!inflateRaw(idat.data() + 2, idat.size() - 2, raw)) return nullptr;   // lewati header zlib 2 byte
    size_t stride = (size_t)w * bpp;
    if (raw.size() < (size_t)h * (stride + 1)) return nullptr;

    std::vector<uint8_t> px((size_t)h * stride);
    for (int y = 0; y < h; y++) {
        int ft = raw[y * (stride + 1)];
        const uint8_t* src = &raw[y * (stride + 1) + 1];
        uint8_t* cur = &px[y * stride]; const uint8_t* up = y ? &px[(y - 1) * stride] : nullptr;
        for (size_t x = 0; x < stride; x++) {
            int a = x >= (size_t)bpp ? cur[x - bpp] : 0, b = up ? up[x] : 0, c = (up && x >= (size_t)bpp) ? up[x - bpp] : 0, v = src[x];
            switch (ft) {
                case 0: break; case 1: v += a; break; case 2: v += b; break;
                case 3: v += (a + b) / 2; break; case 4: v += paeth(a, b, c); break;
                default: return nullptr;
            }
            cur[x] = (uint8_t)v;
        }
    }
    uint8_t* out = (uint8_t*)malloc((size_t)w * h * 4); if (!out) return nullptr;
    for (int i = 0; i < w * h; i++) {
        const uint8_t* p = &px[(size_t)i * bpp]; uint8_t* o = out + (size_t)i * 4;
        switch (ct) {
            case 0: o[0] = o[1] = o[2] = p[0]; o[3] = 255; break;
            case 2: o[0] = p[0]; o[1] = p[1]; o[2] = p[2]; o[3] = 255; break;
            case 3: { size_t k = p[0]; if (k * 3 + 2 < plte.size()) { o[0] = plte[k*3]; o[1] = plte[k*3+1]; o[2] = plte[k*3+2]; } else o[0] = o[1] = o[2] = 0;
                      o[3] = k < trns.size() ? trns[k] : 255; break; }
            case 4: o[0] = o[1] = o[2] = p[0]; o[3] = p[1]; break;
            case 6: o[0] = p[0]; o[1] = p[1]; o[2] = p[2]; o[3] = p[3]; break;
        }
    }
    *W = w; *H = h; return out;
}

}  // namespace mpng
