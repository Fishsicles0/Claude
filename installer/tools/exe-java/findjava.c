/*
 * Evade Launcher: lets Evade-Installer.exe find every Java the Minecraft Launcher installs.
 *
 * Launch4j's own search list (bundledJrePath in installer/build.gradle) holds at most 260 characters, which is room
 * for one Java version. Minecraft 26.1 and newer bring Java 25 (java-runtime-epsilon) instead of 1.21's Java 21
 * (java-runtime-delta), so a PC that had only played 26.x had "no Java".
 *
 * This runs just before Launch4j's start-up code (prepare). It puts the folders that really exist into the variable
 * EVADE_MC_JAVA, separated by ';', and the search list names that variable. Launch4j then checks each one's version
 * as before. If nothing is found the variable is empty and the search goes on to JAVA_HOME, PATH and the registry.
 *
 * See README.md for how it gets into the .exe.
 */
#include <windows.h>

int prepare(const char *lpCmdLine, BOOL jni);

/* Where the Minecraft Launcher keeps its Java: the Store / new launcher, .minecraft, and the old .msi install. */
static const char *const ROOTS[] = {
	"%LOCALAPPDATA%\\Packages\\Microsoft.4297127D64EC6_8wekyb3d8bbwe\\LocalCache\\Local\\runtime\\",
	"%APPDATA%\\.minecraft\\runtime\\",
	"%ProgramFiles(x86)%\\Minecraft Launcher\\runtime\\",
};

/* Java 21 first (what the launcher has always run on), then 25, then 17 (the oldest it runs on). */
static const char *const NAMES[] = {"java-runtime-delta", "java-runtime-epsilon", "java-runtime-gamma"};

#define COUNT(a) ((int) (sizeof(a) / sizeof(a[0])))
#define LIST 4096

int evadePrepare(const char *lpCmdLine, BOOL jni)
{
	static char list[LIST];
	int n, r;
	list[0] = 0;
	for (n = 0; n < COUNT(NAMES); n++)
	{
		for (r = 0; r < COUNT(ROOTS); r++)
		{
			char home[MAX_PATH], javaw[MAX_PATH + 32];
			char spec[MAX_PATH];
			DWORD len, attributes;
			lstrcpyA(spec, ROOTS[r]);
			lstrcatA(spec, NAMES[n]);
			lstrcatA(spec, "\\windows-x64\\");
			lstrcatA(spec, NAMES[n]);
			len = ExpandEnvironmentStringsA(spec, home, MAX_PATH);
			/* 0 or longer than the buffer: failed. A '%' still in front: that variable isn't set. The head of
			   Launch4j adds "\bin\javaw.exe" to a MAX_PATH buffer, so leave room for it. */
			if (len == 0 || len > MAX_PATH - 20 || home[0] == '%') continue;
			lstrcpyA(javaw, home);
			lstrcatA(javaw, "\\bin\\javaw.exe");
			attributes = GetFileAttributesA(javaw);
			if (attributes == INVALID_FILE_ATTRIBUTES || (attributes & FILE_ATTRIBUTE_DIRECTORY)) continue;
			if (lstrlenA(list) + (int) len + 2 > LIST) continue;
			if (list[0]) lstrcatA(list, ";");
			lstrcatA(list, home);
		}
	}
	SetEnvironmentVariableA("EVADE_MC_JAVA", list[0] ? list : NULL);
	return prepare(lpCmdLine, jni);
}
