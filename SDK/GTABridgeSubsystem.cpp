#include "GTABridgeSubsystem.h"
#include "GTABridgeSettings.h"
#include "Common/UdpSocketBuilder.h"
#include "Common/UdpSocketReceiver.h"
#include "Sockets.h"
#include "SocketSubsystem.h"

static_assert(sizeof(GTAB_Header) == 16, "protocol header size");
static_assert(sizeof(GTAB_Vehicle) == 44 && sizeof(GTAB_Ped) == 24, "protocol entity size");

void UGTABridgeSubsystem::Initialize(FSubsystemCollectionBase& Collection)
{
	Super::Initialize(Collection);
	const int32 Port = GetDefault<UGTABridgeSettings>()->ListenPort;
	Socket = FUdpSocketBuilder(TEXT("GTABridge")).AsNonBlocking().AsReusable().BoundToPort(Port).WithReceiveBufferSize(1 << 20).Build();
	if (!Socket) { UE_LOG(LogTemp, Error, TEXT("GTABridge: cannot bind UDP port %d"), Port); return; }
	Receiver = new FUdpSocketReceiver(Socket, FTimespan::FromMilliseconds(10), TEXT("GTABridgeRx"));
	Receiver->OnDataReceived().BindUObject(this, &UGTABridgeSubsystem::OnUdp);
	Receiver->Start();
	UE_LOG(LogTemp, Log, TEXT("GTABridge: listening on UDP %d"), Port);
}

void UGTABridgeSubsystem::Deinitialize()
{
	if (Receiver) { Receiver->Stop(); delete Receiver; Receiver = nullptr; }
	if (Socket) { Socket->Close(); ISocketSubsystem::Get(PLATFORM_SOCKETSUBSYSTEM)->DestroySocket(Socket); Socket = nullptr; }
	Super::Deinitialize();
}

static FGTAXform ToUE(const GTAB_Xform& X) { FGTAXform O; O.Pos = GTAToUE(X.pos); O.Fwd = GTADirToUE(X.fwd); O.Up = GTADirToUE(X.up); return O; }

bool UGTABridgeSubsystem::Decode(const uint8* D, int32 N, FGTAFrame& Out) const
{
	if (N < (int32)(sizeof(GTAB_Header) + sizeof(GTAB_FrameBody))) return false;
	GTAB_Header H; FMemory::Memcpy(&H, D, sizeof(H));
	if (H.magic != GTAB_MAGIC || H.version != GTAB_VERSION || H.type != GTAB_PKT_FRAME) return false;
	GTAB_FrameBody B; FMemory::Memcpy(&B, D + sizeof(H), sizeof(B));
	const int32 NV = FMath::Min<int32>(B.vehicleCount, GTAB_MAX_VEHICLES), NP = FMath::Min<int32>(B.pedCount, GTAB_MAX_PEDS);
	if (N < (int32)(sizeof(H) + sizeof(B) + NV * sizeof(GTAB_Vehicle) + NP * sizeof(GTAB_Ped))) return false;

	Out.Seq = H.seq; Out.Player = ToUE(B.player); Out.Camera = ToUE(B.camera);
	Out.Speed = B.speed; Out.WeatherBlend = FMath::Clamp(B.weatherBlend, 0.f, 1.f);
	Out.HourFloat = B.hour + B.minute / 60.f; Out.WeatherOld = B.weatherOld; Out.WeatherNew = B.weatherNew;
	Out.bPlayerInVehicle = B.playerInVehicle != 0;
	const uint8* P = D + sizeof(H) + sizeof(B);
	Out.Vehicles.SetNum(NV);
	for (int32 i = 0; i < NV; i++, P += sizeof(GTAB_Vehicle)) { GTAB_Vehicle V; FMemory::Memcpy(&V, P, sizeof(V)); Out.Vehicles[i].Id = V.id; Out.Vehicles[i].Model = V.model; Out.Vehicles[i].X = ToUE(V.x); }
	Out.Peds.SetNum(NP);
	for (int32 i = 0; i < NP; i++, P += sizeof(GTAB_Ped)) { GTAB_Ped Pd; FMemory::Memcpy(&Pd, P, sizeof(Pd)); Out.Peds[i].Id = Pd.id; Out.Peds[i].Model = Pd.model; Out.Peds[i].Pos = GTAToUE(Pd.pos); Out.Peds[i].HeadingDeg = FMath::RadiansToDegrees(Pd.heading); }
	return true;
}

void UGTABridgeSubsystem::OnUdp(const FArrayReaderPtr& Data, const FIPv4Endpoint&)
{
	FGTAFrame F;
	if (!Decode(Data->GetData(), Data->Num(), F)) return;
	FScopeLock S(&Lock);
	if (bHasPending && (int32)(F.Seq - Pending.Seq) <= 0) return; // reordered/duplicate
	Pending = MoveTemp(F); bHasPending = true;
}

void UGTABridgeSubsystem::Tick(float)
{
	{
		FScopeLock S(&Lock);
		if (bHasPending) { Frame = MoveTemp(Pending); bHasPending = false; LastRxTime = FPlatformTime::Seconds(); bConnected = true; }
	}
	if (bConnected && FPlatformTime::Seconds() - LastRxTime > GetDefault<UGTABridgeSettings>()->ConnectionTimeoutSeconds) bConnected = false;
}
