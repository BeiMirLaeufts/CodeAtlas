/* CodeAtlas.exe: startet runtime\bin\javaw.exe -jar CodeAtlas.jar ohne Konsolenfenster.
   Build (mingw-w64): siehe packaging/build-windows.sh */
#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#include <windows.h>
#include <shellapi.h>
#include <stdlib.h>
#include <wchar.h>

static int fail(const wchar_t *msg) {
    MessageBoxW(NULL, msg, L"CodeAtlas", MB_OK | MB_ICONERROR);
    return 1;
}

static int exists(const wchar_t *p) {
    DWORD a = GetFileAttributesW(p);
    return a != INVALID_FILE_ATTRIBUTES && !(a & FILE_ATTRIBUTE_DIRECTORY);
}

/* Argument nach den Regeln von CommandLineToArgvW zitieren (dst braucht 2*len+3 Zeichen). */
static void quote(wchar_t *dst, const wchar_t *s) {
    *dst++ = L'"';
    for (;; s++) {
        unsigned bs = 0;
        while (*s == L'\\') { bs++; s++; }
        if (!*s) { while (bs--) { *dst++ = L'\\'; *dst++ = L'\\'; } break; }
        if (*s == L'"') { while (bs--) { *dst++ = L'\\'; *dst++ = L'\\'; } *dst++ = L'\\'; *dst++ = L'"'; }
        else { while (bs--) *dst++ = L'\\'; *dst++ = *s; }
    }
    *dst++ = L'"'; *dst = 0;
}

int WINAPI wWinMain(HINSTANCE hi, HINSTANCE hp, LPWSTR cl, int show) {
    wchar_t dir[MAX_PATH * 2];
    DWORD n = GetModuleFileNameW(NULL, dir, MAX_PATH * 2);
    if (n == 0 || n >= MAX_PATH * 2) return fail(L"Der Programmordner konnte nicht ermittelt werden.");
    wchar_t *slash = wcsrchr(dir, L'\\');
    if (slash) *slash = 0;

    wchar_t java[MAX_PATH * 2], jar[MAX_PATH * 2];
    swprintf(java, MAX_PATH * 2, L"%ls\\runtime\\bin\\javaw.exe", dir);
    swprintf(jar, MAX_PATH * 2, L"%ls\\CodeAtlas.jar", dir);
    if (!exists(java))
        return fail(L"Der Ordner \"runtime\" fehlt oder ist unvollständig.\n\nBitte CodeAtlas vollständig installieren bzw. die ZIP-Datei komplett entpacken (nicht aus der ZIP heraus starten).");
    if (!exists(jar))
        return fail(L"Die Datei CodeAtlas.jar fehlt.\n\nBitte CodeAtlas neu installieren bzw. die ZIP-Datei komplett entpacken.");

    int argc = 0;
    wchar_t **argv = CommandLineToArgvW(GetCommandLineW(), &argc);
    size_t cap = 8192;
    for (int i = 1; argv && i < argc; i++) cap += wcslen(argv[i]) * 2 + 4;
    wchar_t *cmd = (wchar_t *)malloc(cap * sizeof(wchar_t));
    if (!cmd) return fail(L"Zu wenig Arbeitsspeicher.");
    wchar_t q[MAX_PATH * 4 + 4];
    quote(q, java); wcscpy(cmd, q);
    wcscat(cmd, L" -Dfile.encoding=UTF-8 -jar ");
    quote(q, jar); wcscat(cmd, q);
    for (int i = 1; argv && i < argc; i++) {
        wchar_t *a = (wchar_t *)malloc((wcslen(argv[i]) * 2 + 4) * sizeof(wchar_t));
        if (!a) return fail(L"Zu wenig Arbeitsspeicher.");
        quote(a, argv[i]);
        wcscat(cmd, L" "); wcscat(cmd, a);
        free(a);
    }

    STARTUPINFOW si; PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof si); si.cb = sizeof si;
    ZeroMemory(&pi, sizeof pi);
    if (!CreateProcessW(java, cmd, NULL, NULL, FALSE, CREATE_NO_WINDOW, NULL, dir, &si, &pi)) {
        wchar_t msg[256];
        swprintf(msg, 256, L"Java konnte nicht gestartet werden (Fehlercode %lu).", GetLastError());
        return fail(msg);
    }
    CloseHandle(pi.hThread); CloseHandle(pi.hProcess);
    return 0;
}
