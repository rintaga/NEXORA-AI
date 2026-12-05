#include "GTABridgeWorldSync.h"
#include "GTABridgeSubsystem.h"
#include "GTABridgeRenderScaler.h"
#include "GTABridgeSettings.h"
#include "Camera/CameraComponent.h"
#include "Components/StaticMeshComponent.h"
#include "Components/DirectionalLightComponent.h"
#include "Components/SkyLightComponent.h"
#include "Components/ExponentialHeightFogComponent.h"
#include "Engine/DirectionalLight.h"
#include "Engine/ExponentialHeightFog.h"
#include "Engine/SkyLight.h"
#include "Engine/StaticMesh.h"
#include "EngineUtils.h"
#include "Kismet/GameplayStatics.h"
#include "Kismet/KismetMaterialLibrary.h"
#include "Materials/MaterialParameterCollection.h"
#include "GameFramework/PlayerController.h"

namespace
{
	struct FWeather { float Cloud, Rain, Fog, Dust; };
	// Index = GTA SA weather id (0..20)
	const FWeather GWeather[21] = {
		{.10,0,0,0},{.25,0,0,0},{.15,0,.25,0},{.30,0,.30,0},{.75,0,.10,0},            // LA: extrasunny, sunny, smog x2, cloudy
		{.25,0,0,0},{.10,0,0,0},{.75,0,.10,0},{.95,1,.20,0},{.60,0,1,0},              // SF: sunny, extrasunny, cloudy, rainy, foggy
		{.25,0,0,.05},{.10,0,0,.05},{.70,0,0,.05},                                     // Vegas
		{.10,0,0,0},{.25,0,0,0},{.75,0,.10,0},{.95,1,.20,0},                           // countryside (+rainy)
		{.05,0,0,.10},{.20,0,0,.10},{.45,0,.20,1},{0,0,0,0}                            // desert x2, sandstorm, underwater
	};
	FWeather Mix(int32 A, int32 B, float T)
	{
		const FWeather& a = GWeather[FMath::Clamp(A, 0, 20)]; const FWeather& b = GWeather[FMath::Clamp(B, 0, 20)];
		return { FMath::Lerp(a.Cloud, b.Cloud, T), FMath::Lerp(a.Rain, b.Rain, T), FMath::Lerp(a.Fog, b.Fog, T), FMath::Lerp(a.Dust, b.Dust, T) };
	}
}

AGTABridgeWorldSync::AGTABridgeWorldSync()
{
	PrimaryActorTick.bCanEverTick = true;
	Root = CreateDefaultSubobject<USceneComponent>(TEXT("Root")); SetRootComponent(Root);
	Camera = CreateDefaultSubobject<UCameraComponent>(TEXT("GTACamera")); Camera->SetupAttachment(Root);
	Camera->SetUsingAbsoluteLocation(true); Camera->SetUsingAbsoluteRotation(true);
}

void AGTABridgeWorldSync::BeginPlay()
{
	Super::BeginPlay();
	UWorld* W = GetWorld();
	for (TActorIterator<ADirectionalLight> It(W); It; ++It)
	{
		if (It->ActorHasTag("GTABridge.Moon")) Moon = *It; else if (It->ActorHasTag("GTABridge.Sun") || !Sun.IsValid()) Sun = *It;
	}
	for (TActorIterator<AExponentialHeightFog> It(W); It; ++It) { Fog = *It; break; }
	for (TActorIterator<AActor> It(W); It; ++It) if (It->GetClass()->GetName().Contains(TEXT("VolumetricCloud"))) { Clouds = *It; break; } // class header path differs between 5.x versions
	for (TActorIterator<ASkyLight> It(W); It; ++It) { Sky = *It; break; }
	for (TActorIterator<AActor> It(W); It; ++It) if (It->ActorHasTag("GTABridge.FakeClouds")) FakeClouds.Add(*It);
	if (GetDefault<UGTABridgeSettings>()->bDriveViewCamera)
		if (APlayerController* PC = UGameplayStatics::GetPlayerController(this, 0)) PC->SetViewTarget(this);
}

UStaticMesh* AGTABridgeWorldSync::ResolveMesh(const TMap<int32, TSoftObjectPtr<UStaticMesh>>& ByModel, const TSoftObjectPtr<UStaticMesh>& Default, int32 Model)
{
	const bool bPed = &ByModel == &GetDefault<UGTABridgeSettings>()->PedMeshByModel;
	const int32 Key = bPed ? (Model | 0x10000) : Model;
	if (TObjectPtr<UStaticMesh>* C = MeshCache.Find(Key)) return *C;
	const TSoftObjectPtr<UStaticMesh>* Ptr = ByModel.Find(Model);
	UStaticMesh* M = (Ptr ? *Ptr : Default).LoadSynchronous();
	MeshCache.Add(Key, M); return M;
}

UStaticMeshComponent* AGTABridgeWorldSync::Acquire(TMap<uint32, FPooled>& Map, TArray<UStaticMeshComponent*>& Free, uint32 Id)
{
	if (FPooled* P = Map.Find(Id)) return P->Comp;
	UStaticMeshComponent* C = Free.Num() ? Free.Pop() : nullptr;
	if (!C)
	{
		C = NewObject<UStaticMeshComponent>(this);
		C->SetMobility(EComponentMobility::Movable); C->SetCollisionEnabled(ECollisionEnabled::NoCollision);
		C->SetUsingAbsoluteLocation(true); C->SetUsingAbsoluteRotation(true); C->SetUsingAbsoluteScale(true);
		C->SetupAttachment(Root); C->RegisterComponent();
	}
	FPooled P; P.Comp = C; Map.Add(Id, P);
	C->SetVisibility(true);
	return C;
}

void AGTABridgeWorldSync::Recycle(TMap<uint32, FPooled>& Map, TArray<UStaticMeshComponent*>& Free, double Now)
{
	for (auto It = Map.CreateIterator(); It; ++It)
		if (Now - It->Value.LastSeen > 0.25) { It->Value.Comp->SetVisibility(false); Free.Add(It->Value.Comp); It.RemoveCurrent(); }
}

void AGTABridgeWorldSync::SyncVehicles(float Dt)
{
	const UGTABridgeSettings* S = GetDefault<UGTABridgeSettings>(); const double Now = GetWorld()->GetTimeSeconds();
	for (const FGTAVehicleState& V : GetGameInstance()->GetSubsystem<UGTABridgeSubsystem>()->GetFrame().Vehicles)
	{
		UStaticMeshComponent* C = Acquire(Vehicles, FreeVehicles, V.Id); FPooled& P = Vehicles[V.Id];
		const FRotator Target = FRotationMatrix::MakeFromXZ(V.X.Fwd, V.X.Up).Rotator();
		if (P.Model != V.Model)
		{
			P.Model = V.Model; C->SetStaticMesh(ResolveMesh(S->VehicleMeshByModel, S->DefaultVehicleMesh, V.Model));
			if (!S->VehicleMeshByModel.Contains(V.Model)) C->SetWorldScale3D(FVector(4.5, 2.0, 1.4));
			C->SetWorldLocationAndRotation(V.X.Pos, Target);
		}
		else C->SetWorldLocationAndRotation(FMath::VInterpTo(C->GetComponentLocation(), V.X.Pos, Dt, S->InterpolationSpeed), FMath::RInterpTo(C->GetComponentRotation(), Target, Dt, S->InterpolationSpeed));
		P.LastSeen = Now;
	}
	Recycle(Vehicles, FreeVehicles, Now);
}

void AGTABridgeWorldSync::SyncPeds(float Dt)
{
	const UGTABridgeSettings* S = GetDefault<UGTABridgeSettings>(); const double Now = GetWorld()->GetTimeSeconds();
	for (const FGTAPedState& Pd : GetGameInstance()->GetSubsystem<UGTABridgeSubsystem>()->GetFrame().Peds)
	{
		UStaticMeshComponent* C = Acquire(Peds, FreePeds, Pd.Id); FPooled& P = Peds[Pd.Id];
		const FRotator Target(0, -Pd.HeadingDeg, 0);   // GTA heading is CCW from north; UE yaw is CW (+X north -> +Y east)
		if (P.Model != Pd.Model)
		{
			P.Model = Pd.Model; C->SetStaticMesh(ResolveMesh(S->PedMeshByModel, S->DefaultPedMesh, Pd.Model));
			if (!S->PedMeshByModel.Contains(Pd.Model)) C->SetWorldScale3D(FVector(0.5, 0.5, 1.8));
			C->SetWorldLocationAndRotation(Pd.Pos, Target);
		}
		else C->SetWorldLocationAndRotation(FMath::VInterpTo(C->GetComponentLocation(), Pd.Pos, Dt, S->InterpolationSpeed), FMath::RInterpTo(C->GetComponentRotation(), Target, Dt, S->InterpolationSpeed));
		P.LastSeen = Now;
	}
	Recycle(Peds, FreePeds, Now);
}

void AGTABridgeWorldSync::UpdateAtmosphere(float Dt)
{
	UGameInstance* GI = GetGameInstance();
	const FGTAFrame& F = GI->GetSubsystem<UGTABridgeSubsystem>()->GetFrame();
	const UGTABridgeRenderScaler* RS = GI->GetSubsystem<UGTABridgeRenderScaler>();

	// --- time of day -> sun / moon ------------------------------------------------------------------------------
	const float Elev = -((F.HourFloat - 6.f) / 12.f) * 180.f;                 // 06:00 horizon, 12:00 zenith, 18:00 horizon
	const float SunUp = FMath::Clamp(FMath::Sin(FMath::DegreesToRadians(-Elev)), -1.f, 1.f);
	const float Overcast = 1.f - 0.75f * Cloud;
	if (Sun.IsValid())
	{
		Sun->SetActorRotation(FRotator(Elev, SunYawDegrees, 0));
		Sun->GetLightComponent()->SetIntensity(SunMaxIntensity * FMath::Clamp(SunUp * 4.f, 0.f, 1.f) * Overcast);
	}
	if (Moon.IsValid())
	{
		Moon->SetActorRotation(FRotator(Elev + 180.f, SunYawDegrees, 0));
		Moon->GetLightComponent()->SetIntensity(MoonMaxIntensity * FMath::Clamp(-SunUp * 4.f, 0.f, 1.f) * Overcast);
	}

	// --- weather (smoothed) -------------------------------------------------------------------------------------
	const FWeather Wt = Mix(F.WeatherOld, F.WeatherNew, F.WeatherBlend);
	const float A = 1.f - FMath::Exp(-Dt * 0.8f);
	Cloud = FMath::Lerp(Cloud, Wt.Cloud, A); Rain = FMath::Lerp(Rain, Wt.Rain, A); FogAmt = FMath::Lerp(FogAmt, Wt.Fog, A); Dust = FMath::Lerp(Dust, Wt.Dust, A);
	if (Fog.IsValid()) Fog->GetComponent()->SetFogDensity(0.01f + 0.06f * FogAmt + 0.02f * Rain + 0.03f * Dust);
	if (WeatherCollection)
	{
		UKismetMaterialLibrary::SetScalarParameterValue(this, WeatherCollection, "CloudCoverage", Cloud);
		UKismetMaterialLibrary::SetScalarParameterValue(this, WeatherCollection, "CloudDensity", 0.4f + 0.6f * Cloud);
		UKismetMaterialLibrary::SetScalarParameterValue(this, WeatherCollection, "Wetness", Rain);
	}
	OnWeatherChanged(Rain, FogAmt, Cloud, Dust);

	// --- clouds: volumetric when the GPU/RHI can afford it, else the cheap dome -----------------------------------
	const bool bVol = RS && RS->UseVolumetricClouds();
	if (Clouds.IsValid()) Clouds->SetActorHiddenInGame(!bVol);
	for (const TWeakObjectPtr<AActor>& A2 : FakeClouds) if (A2.IsValid()) A2->SetActorHiddenInGame(bVol);

	// --- keep the sky lighting in sync with the changing sky, but only a few times a minute ---------------------
	SkyRecaptureTimer += Dt;
	if (Sky.IsValid() && SkyRecaptureTimer > 10.f) { SkyRecaptureTimer = 0; Sky->GetLightComponent()->RecaptureSky(); }
}

void AGTABridgeWorldSync::Tick(float Dt)
{
	Super::Tick(Dt);
	UGTABridgeSubsystem* Sub = GetGameInstance()->GetSubsystem<UGTABridgeSubsystem>();
	if (!Sub || !Sub->IsConnected()) return;
	const FGTAFrame& F = Sub->GetFrame();
	if (GetDefault<UGTABridgeSettings>()->bDriveViewCamera)
	{
		const FRotator R = FRotationMatrix::MakeFromXZ(F.Camera.Fwd, F.Camera.Up).Rotator();
		Camera->SetWorldLocationAndRotation(FMath::VInterpTo(Camera->GetComponentLocation(), F.Camera.Pos, Dt, 40.f), FMath::RInterpTo(Camera->GetComponentRotation(), R, Dt, 40.f));
	}
	SetActorLocation(F.Player.Pos);
	SyncVehicles(Dt); SyncPeds(Dt); UpdateAtmosphere(Dt);
}
