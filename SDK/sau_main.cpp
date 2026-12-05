#include "amlmod.h"
#include "sau_Log.h"
#include "sau_GameVersion.h"

#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

MYMOD(net.sau.unreallayer, SA Unreal Layer, 0.1.0, SAUnrealLayer)

namespace {

constexpr const char* kReportFile = "SAUnrealLayer_report.txt";
constexpr const char* kSAUtilsGuid = "net.rusjj.gtasa.utils";

constexpr const char* kProbeSymbols[] = {
    "_ZN8CShadows8ShutdownEv",
    "_ZN10CTimeCycle10m_fFarClipE",
    "_ZN7CCamera24DrawBordersForWideScreenEv",
    "_Z19RwCameraBeginUpdateP8RwCamera",
    "_Z17RwCameraEndUpdateP8RwCamera",
    "_ZN12SelectScreen7AddItemEPNS_13MenuSelectionE",
};

char g_report[2048];
size_t g_reportLen = 0;

void Report(const char* fmt, ...) __attribute__((format(printf, 1, 2)));

void Report(const char* fmt, ...)
{
    char line[256];
    va_list args;
    va_start(args, fmt);
    vsnprintf(line, sizeof(line), fmt, args);
    va_end(args);

    SAU_LOGI("%s", line);

    const size_t len = strlen(line);
    if(g_reportLen + len + 2 > sizeof(g_report)) return;

    memcpy(g_report + g_reportLen, line, len);
    g_reportLen += len;
    g_report[g_reportLen++] = '\n';
    g_report[g_reportLen] = 0;
}

void FlushReport()
{
    const char* dir = aml->GetAndroidDataPath();
    if(!dir || !dir[0]) return;

    const size_t dirLen = strlen(dir);
    char path[512];
    snprintf(path, sizeof(path), "%s%s%s", dir, dir[dirLen - 1] == '/' ? "" : "/", kReportFile);

    FILE* file = fopen(path, "w");
    if(!file) return;

    fwrite(g_report, 1, g_reportLen, file);
    fclose(file);
}

} // namespace

ON_MOD_LOAD()
{
    Report("SA Unreal Layer 0.1.0 - Part 1 smoke test");

    const uintptr_t base = aml->GetLib(sau::kGameLibName);
    void* handle = aml->GetLibHandle(sau::kGameLibName);
    const uintptr_t length = aml->GetLibLength(sau::kGameLibName);

    Report("libGTASA base=0x%08X length=0x%08X handle=%s", (unsigned)base, (unsigned)length, handle ? "ok" : "null");
    if(!base || !handle)
    {
        Report("RESULT: libGTASA.so tidak ditemukan, plugin tidak aktif");
        FlushReport();
        return;
    }

    const sau::GameVersion version = sau::DetectGameVersion(base, length);
    Report("Versi GTA SA: %s", version == sau::GameVersion::Sa200 ? "2.00 (signature cocok)" : "TIDAK DIKENALI");
    if(version != sau::GameVersion::Sa200)
    {
        Report("RESULT: safe mode, tidak ada patch atau hook yang dipasang");
        FlushReport();
        return;
    }

    int resolved = 0;
    const int total = (int)(sizeof(kProbeSymbols) / sizeof(kProbeSymbols[0]));
    for(int i = 0; i < total; ++i)
    {
        if(aml->GetSym(handle, kProbeSymbols[i])) ++resolved;
        else Report("simbol hilang: %s", kProbeSymbols[i]);
    }
    Report("Simbol ter-resolve: %d/%d", resolved, total);

    Report("Mod SAUtils terdaftar: %s", aml->HasMod(kSAUtilsGuid) ? "ya" : "tidak");
    Report("Interface SAUtils: %s", GetInterface("SAUtils") ? "ada" : "TIDAK ada");

    Report("RESULT: OK (Part 1). Belum ada hook yang dipasang.");
    FlushReport();
}
