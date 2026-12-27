using System.IO;
using UnrealBuildTool;

// Le nexus dans Satisfactory. FactoryGame : seulement pour LIRE les bâtiments autour d'une porte quand on accueille quelqu'un. Rien n'y est écrit.
public class NexusPortes : ModuleRules
{
	public NexusPortes(ReadOnlyTargetRules Target) : base(Target)
	{
		PCHUsage = PCHUsageMode.UseExplicitOrSharedPCHs;
		CppStandard = CppStandardVersion.Cpp20;
		PublicDependencyModuleNames.AddRange(new string[] {
			"Core", "CoreUObject", "Engine", "Json", "Slate", "SlateCore", "ApplicationCore", "InputCore", "RenderCore", "RHI", "MeshDescription", "StaticMeshDescription",
			"FactoryGame", "AbstractInstance"
		});
		// la bibliothèque commune (pont/, Rust), liée dans la DLL : outils/embarquer.sh (jamais dans git). Aucun programme à côté.
		string Pont = Path.GetFullPath(Path.Combine(ModuleDirectory, "..", "ThirdParty", "NexusPont"));
		PrivateIncludePaths.Add(Pont);
		foreach (string L in Directory.GetFiles(Pont, "*.lib")) PublicAdditionalLibraries.Add(L);
		PublicSystemLibraries.AddRange(new string[] { "bcrypt.lib", "advapi32.lib", "ntdll.lib", "userenv.lib", "ws2_32.lib", "dbghelp.lib", "synchronization.lib", "crypt32.lib", "secur32.lib", "iphlpapi.lib", "ole32.lib", "oleaut32.lib", "propsys.lib", "runtimeobject.lib", "user32.lib" });
	}
}
