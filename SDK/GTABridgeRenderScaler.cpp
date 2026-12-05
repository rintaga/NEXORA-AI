#include "GTABridgeRenderScaler.h"
#include "RHI.h"
#include "DynamicRHI.h"
#include "HAL/IConsoleManager.h"
#include "HAL/PlatformMemory.h"

namespace
{
	void SetCVarF(const TCHAR* Name, float V) { if (IConsoleVariable* C = IConsoleManager::Get().FindConsoleVariable(Name)) C->Set(V, ECVF_SetByGameSetting); }
	void SetCVarI(const TCHAR* Name, int32 V) { if (IConsoleVariable* C = IConsoleManager::Get().FindConsoleVariable(Name)) C->Set(V, ECVF_SetByGameSetting); }

	/** First integer after `Key` in `S` (e.g. "Adreno (TM) 740" with "Adreno" -> 740). */
	int32 NumberAfter(const FString& S, const TCHAR* Key)
	{
		const int32 At = S.Find(Key, ESearchCase::IgnoreCase);
		if (At == INDEX_NONE) return -1;
		for (int32 i = At + FCString::Strlen(Key); i < S.Len(); i++)
			if (FChar::IsDigit(S[i])) { int32 N = 0; while (i < S.Len() && FChar::IsDigit(S[i])) N = N * 10 + (S[i++] - '0'); return N; }
		return -1;
	}

	struct FProfile { float ScreenPctMax, ScreenPctMin; int32 CloudSamplesMax, CloudSamplesMin; int32 CloudShadow, CloudSkyAO; };
	const FProfile Profiles[] = {
		/* Low    */ { 60, 45,  0,  0, 0, 0 },
		/* Medium */ { 75, 55, 64, 24, 0, 0 },
		/* High   */ { 90, 65, 128, 40, 1, 0 },
		/* Ultra  */ { 100, 75, 256, 64, 1, 1 },
	};
}

EGTAQualityTier UGTABridgeRenderScaler::DetectTier()
{
	int32 Score = 1; // 0 low .. 3 ultra
	const FString G = GPUName;
	const int32 Adreno = NumberAfter(G, TEXT("Adreno"));
	const int32 MaliG = NumberAfter(G, TEXT("-G"));              // Mali-G78 / Immortalis-G715
	const int32 Xclipse = NumberAfter(G, TEXT("Xclipse"));
	if (Adreno > 0)      Score = Adreno >= 740 ? 3 : Adreno >= 650 ? 2 : Adreno >= 610 ? 1 : 0;
	else if (G.Contains(TEXT("Immortalis"))) Score = 3;
	else if (MaliG > 0)  Score = MaliG >= 720 ? 3 : MaliG >= 710 ? 2 : MaliG >= 76 ? 1 : 0;
	else if (Xclipse > 0) Score = Xclipse >= 920 ? 3 : 2;
	else if (G.Contains(TEXT("PowerVR"))) Score = 0;
	else if (G.Contains(TEXT("NVIDIA")) || G.Contains(TEXT("GeForce")) || G.Contains(TEXT("Radeon")) || G.Contains(TEXT("Apple"))) Score = 3;
	else if (G.Contains(TEXT("Intel"))) Score = 1;

	const uint32 RamGB = FPlatformMemory::GetConstants().TotalPhysicalGB;
	if (RamGB < 4) Score = FMath::Min(Score, 0); else if (RamGB < 6) Score = FMath::Min(Score, 1); else if (RamGB < 8) Score = FMath::Min(Score, 2);
	if (RHIGetInterfaceType() == ERHIInterfaceType::OpenGL) Score = FMath::Min(Score, 1); // GLES: no compute-heavy effects
	return (EGTAQualityTier)(1 + Score);
}

void UGTABridgeRenderScaler::Initialize(FSubsystemCollectionBase& Collection)
{
	Super::Initialize(Collection);
	RHIName = GDynamicRHI ? GDynamicRHI->GetName() : TEXT("Unknown");
	GPUName = GRHIAdapterName;
	const UGTABridgeSettings* S = GetDefault<UGTABridgeSettings>();
	ApplyTier(S->ForceTier == EGTAQualityTier::Auto ? DetectTier() : S->ForceTier);
	UE_LOG(LogTemp, Log, TEXT("GTABridge: RHI=%s GPU=%s tier=%d volumetricClouds=%d"), *RHIName, *GPUName, (int32)Tier, bVolumetricClouds);
}

void UGTABridgeRenderScaler::ApplyTier(EGTAQualityTier T)
{
	Tier = T;
	// Volumetric clouds need SM5+. Vulkan-ES3.1 and OpenGL ES stay on the fake cloud layer.
	bVolumetricClouds = GMaxRHIFeatureLevel >= ERHIFeatureLevel::SM5 && RHIGetInterfaceType() != ERHIInterfaceType::OpenGL
		&& Profiles[(int32)T - 1].CloudSamplesMax > 0;
	SetCVarI(TEXT("r.VolumetricCloud"), bVolumetricClouds ? 1 : 0);
	const FProfile& P = Profiles[(int32)T - 1];
	SetCVarI(TEXT("r.VolumetricCloud.ShadowMap"), P.CloudShadow);
	SetCVarI(TEXT("r.VolumetricCloud.SkyAO"), P.CloudSkyAO);
	if (RHIGetInterfaceType() == ERHIInterfaceType::OpenGL) { SetCVarI(TEXT("r.Mobile.AntiAliasing"), 0); SetCVarI(TEXT("r.MobileHDR"), T >= EGTAQualityTier::Medium ? 1 : 0); }
	Load = 1.f; ApplyLoad(Load);
}

void UGTABridgeRenderScaler::ApplyLoad(float L)
{
	const FProfile& P = Profiles[(int32)Tier - 1];
	SetCVarF(TEXT("r.ScreenPercentage"), FMath::Lerp(P.ScreenPctMin, P.ScreenPctMax, L));
	if (bVolumetricClouds)
	{
		const int32 N = (int32)FMath::Lerp((float)P.CloudSamplesMin, (float)P.CloudSamplesMax, L);
		SetCVarI(TEXT("r.VolumetricCloud.ViewRaySampleMaxCount"), N);
		SetCVarI(TEXT("r.VolumetricCloud.ReflectionRaySampleMaxCount"), FMath::Max(8, N / 4));
	}
}

void UGTABridgeRenderScaler::Tick(float DeltaTime)
{
	const UGTABridgeSettings* S = GetDefault<UGTABridgeSettings>();
	if (!S->bAdaptiveQuality) return;
	Accum += DeltaTime; Frames++;
	if (Accum < 1.f) return;                      // evaluate once per second
	AvgFrameMs = 1000.f * Accum / Frames; Accum = 0; Frames = 0;
	const float TargetMs = 1000.f / S->TargetFPS;
	if (AvgFrameMs > TargetMs * 1.12f)      { Load = FMath::Max(0.f, Load - 0.15f); GoodSeconds = 0; ApplyLoad(Load); }
	else if (AvgFrameMs < TargetMs * 0.85f) { GoodSeconds += 1.f; if (GoodSeconds >= 4.f && Load < 1.f) { Load = FMath::Min(1.f, Load + 0.08f); GoodSeconds = 0; ApplyLoad(Load); } }
	else GoodSeconds = 0;
}
