#pragma once
#include "CoreMinimal.h"
#include "GameFramework/Actor.h"
#include "GTABridgeWorldSync.generated.h"

class UStaticMeshComponent; class UCameraComponent; class UMaterialParameterCollection;
class ADirectionalLight; class AExponentialHeightFog; class ASkyLight;

/**
 * Drop one of these in your level. It mirrors the GTA world (player, nearby vehicles, nearby peds, camera, clock,
 * weather) into Unreal and drives sun/moon, fog and clouds.
 *
 * Optional level setup (all found automatically; tag actors to choose which):
 *   Directional light tagged GTABridge.Sun / GTABridge.Moon, ExponentialHeightFog, SkyLight, VolumetricCloud,
 *   and any cheap cloud-dome actors tagged GTABridge.FakeClouds (used when volumetric clouds are unavailable).
 */
UCLASS()
class GTABRIDGE_API AGTABridgeWorldSync : public AActor
{
	GENERATED_BODY()
public:
	AGTABridgeWorldSync();
	virtual void BeginPlay() override;
	virtual void Tick(float DeltaTime) override;

	/** Optional: collection with scalar params "CloudCoverage", "CloudDensity", "Wetness" for your cloud/ground materials. */
	UPROPERTY(EditAnywhere, Category = "Atmosphere") TObjectPtr<UMaterialParameterCollection> WeatherCollection;
	/** Compass offset of the sun path in degrees. */
	UPROPERTY(EditAnywhere, Category = "Atmosphere") float SunYawDegrees = 30.f;
	UPROPERTY(EditAnywhere, Category = "Atmosphere") float SunMaxIntensity = 10.f;
	UPROPERTY(EditAnywhere, Category = "Atmosphere") float MoonMaxIntensity = 0.35f;

	/** Hook for rain / dust / lightning FX in Blueprint (values 0..1, smoothed). */
	UFUNCTION(BlueprintImplementableEvent, Category = "GTABridge") void OnWeatherChanged(float Rain, float Fog, float Cloud, float Dust);

protected:
	UPROPERTY(VisibleAnywhere) TObjectPtr<USceneComponent> Root;
	UPROPERTY(VisibleAnywhere) TObjectPtr<UCameraComponent> Camera;

private:
	struct FPooled { UStaticMeshComponent* Comp = nullptr; double LastSeen = 0; int32 Model = -1; };
	void SyncVehicles(float Dt); void SyncPeds(float Dt); void UpdateAtmosphere(float Dt);
	UStaticMeshComponent* Acquire(TMap<uint32, FPooled>& Map, TArray<UStaticMeshComponent*>& Free, uint32 Id);
	UStaticMesh* ResolveMesh(const TMap<int32, TSoftObjectPtr<UStaticMesh>>& ByModel, const TSoftObjectPtr<UStaticMesh>& Default, int32 Model);
	void Recycle(TMap<uint32, FPooled>& Map, TArray<UStaticMeshComponent*>& Free, double Now);

	TMap<uint32, FPooled> Vehicles, Peds; TArray<UStaticMeshComponent*> FreeVehicles, FreePeds;
	TMap<int32, TObjectPtr<UStaticMesh>> MeshCache;
	TWeakObjectPtr<ADirectionalLight> Sun, Moon; TWeakObjectPtr<AExponentialHeightFog> Fog; TWeakObjectPtr<AActor> Clouds; TWeakObjectPtr<ASkyLight> Sky;
	TArray<TWeakObjectPtr<AActor>> FakeClouds;
	float Rain = 0, FogAmt = 0, Cloud = 0, Dust = 0, SkyRecaptureTimer = 0; bool bCloudsConfigured = false;
};
