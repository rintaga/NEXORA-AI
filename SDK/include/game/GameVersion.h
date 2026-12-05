#pragma once

#include <stdint.h>

namespace sau {

constexpr const char* kGameLibName = "libGTASA.so";

constexpr uintptr_t kSig200Offset = 0x202020;
constexpr uint32_t kSig200Value = 0xE8BDB001;

enum class GameVersion : uint8_t
{
    Unknown = 0,
    Sa200,
};

inline GameVersion DetectGameVersion(uintptr_t base, uintptr_t length)
{
    if(base == 0) return GameVersion::Unknown;
    if(length != 0 && length < kSig200Offset + sizeof(uint32_t)) return GameVersion::Unknown;

    const uint32_t value = *reinterpret_cast<const uint32_t*>(base + kSig200Offset);
    return value == kSig200Value ? GameVersion::Sa200 : GameVersion::Unknown;
}

} // namespace sau
