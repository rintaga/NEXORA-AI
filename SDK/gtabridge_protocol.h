/* GTABridge wire protocol v1. Shared by the GTA-side sender (C, ARM32) and the UE plugin (C++).
 * Little-endian, packed, one UDP datagram per frame. Coordinates are GTA native (metres, X east, Y north, Z up). */
#ifndef GTABRIDGE_PROTOCOL_H
#define GTABRIDGE_PROTOCOL_H
#include <stdint.h>

#define GTAB_MAGIC        0x42415447u  /* 'GTAB' */
#define GTAB_VERSION      1
#define GTAB_PKT_FRAME    1
#define GTAB_MAX_VEHICLES 16
#define GTAB_MAX_PEDS     24

#pragma pack(push, 1)
typedef struct { uint32_t magic; uint16_t version; uint16_t type; uint32_t seq; uint32_t timeMs; } GTAB_Header;
typedef struct { float pos[3]; float fwd[3]; float up[3]; } GTAB_Xform;
typedef struct { uint32_t id; uint16_t model; uint16_t flags; GTAB_Xform x; } GTAB_Vehicle;
typedef struct { uint32_t id; uint16_t model; uint16_t flags; float pos[3]; float heading; } GTAB_Ped;
typedef struct {
    GTAB_Xform player, camera;
    float speed;           /* m/frame-ish, as returned by FindPlayerSpeed */
    float weatherBlend;    /* CWeather::InterpolationValue 0..1 */
    uint8_t hour, minute, weatherOld, weatherNew;
    uint8_t playerInVehicle, vehicleCount, pedCount, reserved;
} GTAB_FrameBody;
#pragma pack(pop)
/* Datagram = Header + FrameBody + vehicleCount*Vehicle + pedCount*Ped   (max 1384 bytes: fits one MTU) */
#endif
