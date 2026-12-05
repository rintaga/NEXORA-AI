#pragma once
#include "CoreMinimal.h"
#include "Engine/DeveloperSettings.h"
#include "GTABridgeSettings.generated.h"

UENUM(BlueprintType)
enum class EGTAQualityTier : uint8 { Auto, Low, Medium, High, Ultra };

/** Project Settings > Plugins > GTA Bridge */
UCLASS(Config = Game, DefaultConfig, meta = (DisplayName = "GTA Bridge"))
class GTABRIDGE_API UGTABridgeSettings : public UDeveloperSettings
{
	GENERATED_BODY()
public:
	UGTABridgeSettings() { CategoryName = TEXT("Plugins"); }

	/** UDP port to listen on (must match the sender's target.txt). */
	UPROPERTY(Config, EditAnywhere, Category = "Network") int32 ListenPort = 7777;
	/** Drop a frame if it is older than the newest one (UDP reorder protection is always on). */
	UPROPERTY(Config, EditAnywhere, Category = "Network") float ConnectionTimeoutSeconds = 2.f;

	/** Auto = pick from RHI (Vulkan / OpenGL ES), GPU name and RAM. */
	UPROPERTY(Config, EditAnywhere, Category = "Rendering") EGTAQualityTier ForceTier = EGTAQualityTier::Auto;
	/** Adjust resolution scale + cloud sample count at runtime to hold TargetFPS. */
	UPROPERTY(Config, EditAnywhere, Category = "Rendering") bool bAdaptiveQuality = true;
	UPROPERTY(Config, EditAnywhere, Category = "Rendering", meta = (ClampMin = 20, ClampMax = 120)) float TargetFPS = 30.f;

	/** Fallback meshes when no model-specific mapping exists. */
	UPROPERTY(Config, EditAnywhere, Category = "World") TSoftObjectPtr<UStaticMesh> DefaultVehicleMesh = TSoftObjectPtr<UStaticMesh>(FSoftObjectPath(TEXT("/Engine/BasicShapes/Cube.Cube")));
	UPROPERTY(Config, EditAnywhere, Category = "World") TSoftObjectPtr<UStaticMesh> DefaultPedMesh = TSoftObjectPtr<UStaticMesh>(FSoftObjectPath(TEXT("/Engine/BasicShapes/Cylinder.Cylinder")));
	/** GTA model id -> your own realistic mesh (e.g. 411 Infernus). */
	UPROPERTY(Config, EditAnywhere, Category = "World") TMap<int32, TSoftObjectPtr<UStaticMesh>> VehicleMeshByModel;
	UPROPERTY(Config, EditAnywhere, Category = "World") TMap<int32, TSoftObjectPtr<UStaticMesh>> PedMeshByModel;
	UPROPERTY(Config, EditAnywhere, Category = "World") float InterpolationSpeed = 18.f;
	/** Fly the UE player camera with the GTA camera. */
	UPROPERTY(Config, EditAnywhere, Category = "World") bool bDriveViewCamera = true;
};
