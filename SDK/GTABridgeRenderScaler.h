#pragma once
#include "CoreMinimal.h"
#include "Subsystems/GameInstanceSubsystem.h"
#include "Tickable.h"
#include "GTABridgeSettings.h"
#include "GTABridgeRenderScaler.generated.h"

/**
 * Picks a rendering profile from the RHI (Vulkan / OpenGL ES / desktop), the GPU family (Adreno, Mali, Xclipse,
 * PowerVR, desktop) and RAM, applies it through console variables, and then keeps frame time near TargetFPS by
 * trading resolution scale and cloud ray-march samples.
 *
 * Volumetric clouds are only used when the RHI really runs at SM5 or higher (Vulkan SM5 / desktop). On OpenGL ES
 * and ES3.1 Vulkan the plugin switches to the cheap "fake cloud" layer (actors tagged GTABridge.FakeClouds).
 */
UCLASS()
class GTABRIDGE_API UGTABridgeRenderScaler : public UGameInstanceSubsystem, public FTickableGameObject
{
	GENERATED_BODY()
public:
	virtual void Initialize(FSubsystemCollectionBase& Collection) override;
	virtual void Tick(float DeltaTime) override;
	virtual TStatId GetStatId() const override { RETURN_QUICK_DECLARE_CYCLE_STAT(UGTABridgeRenderScaler, STATGROUP_Tickables); }

	UFUNCTION(BlueprintPure, Category = "GTABridge") EGTAQualityTier GetTier() const { return Tier; }
	UFUNCTION(BlueprintPure, Category = "GTABridge") bool UseVolumetricClouds() const { return bVolumetricClouds; }
	UFUNCTION(BlueprintPure, Category = "GTABridge") FString GetRHIName() const { return RHIName; }
	UFUNCTION(BlueprintPure, Category = "GTABridge") FString GetGPUName() const { return GPUName; }
	UFUNCTION(BlueprintCallable, Category = "GTABridge") void ForceTier(EGTAQualityTier NewTier) { ApplyTier(NewTier == EGTAQualityTier::Auto ? DetectTier() : NewTier); }

private:
	EGTAQualityTier DetectTier();
	void ApplyTier(EGTAQualityTier T);
	void ApplyLoad(float Load01);

	EGTAQualityTier Tier = EGTAQualityTier::Medium;
	bool bVolumetricClouds = false;
	FString RHIName, GPUName;
	float Load = 1.f;          // 1 = tier maximum, 0 = tier minimum
	float AvgFrameMs = 33.f;   // smoothed
	float Accum = 0.f; int32 Frames = 0; float GoodSeconds = 0.f;
};
