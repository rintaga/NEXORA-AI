#pragma once
#include "CoreMinimal.h"
#include "Subsystems/GameInstanceSubsystem.h"
#include "Tickable.h"
#include "GTABridgeProtocol.h"
#include "Serialization/ArrayReader.h"
#include "Interfaces/IPv4/IPv4Endpoint.h"
#include "GTABridgeSubsystem.generated.h"

class FSocket;
class FUdpSocketReceiver;

/** Latest decoded frame, already converted to Unreal space (cm, X fwd/north, Y right/east, Z up). */
struct FGTAXform { FVector Pos = FVector::ZeroVector; FVector Fwd = FVector::ForwardVector; FVector Up = FVector::UpVector; };
struct FGTAVehicleState { uint32 Id = 0; int32 Model = 0; FGTAXform X; };
struct FGTAPedState { uint32 Id = 0; int32 Model = 0; FVector Pos = FVector::ZeroVector; float HeadingDeg = 0; };
struct FGTAFrame
{
	FGTAXform Player, Camera; float Speed = 0, WeatherBlend = 0; float HourFloat = 12.f;
	int32 WeatherOld = 0, WeatherNew = 0; bool bPlayerInVehicle = false;
	TArray<FGTAVehicleState> Vehicles; TArray<FGTAPedState> Peds; uint32 Seq = 0;
};

/** GTA (x east, y north, z up, metres) -> UE (x north, y east, z up, cm). Handedness is preserved by the swap. */
FORCEINLINE FVector GTAToUE(const float V[3]) { return FVector(V[1], V[0], V[2]) * 100.0; }
FORCEINLINE FVector GTADirToUE(const float V[3]) { return FVector(V[1], V[0], V[2]); }

UCLASS()
class GTABRIDGE_API UGTABridgeSubsystem : public UGameInstanceSubsystem, public FTickableGameObject
{
	GENERATED_BODY()
public:
	virtual void Initialize(FSubsystemCollectionBase& Collection) override;
	virtual void Deinitialize() override;

	// FTickableGameObject
	virtual void Tick(float DeltaTime) override;
	virtual TStatId GetStatId() const override { RETURN_QUICK_DECLARE_CYCLE_STAT(UGTABridgeSubsystem, STATGROUP_Tickables); }
	virtual bool IsTickableWhenPaused() const override { return true; }

	bool IsConnected() const { return bConnected; }
	const FGTAFrame& GetFrame() const { return Frame; }

private:
	void OnUdp(const FArrayReaderPtr& Data, const FIPv4Endpoint& From);
	bool Decode(const uint8* Data, int32 Num, FGTAFrame& Out) const;

	FSocket* Socket = nullptr;
	FUdpSocketReceiver* Receiver = nullptr;
	FCriticalSection Lock;
	FGTAFrame Pending; bool bHasPending = false;
	FGTAFrame Frame; bool bConnected = false; double LastRxTime = 0; uint32 LastSeq = 0;
};
