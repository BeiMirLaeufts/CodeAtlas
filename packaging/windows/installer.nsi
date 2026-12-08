; NSIS-Installer für CodeAtlas (pro Benutzer, ohne Administratorrechte).
; Aufruf: makensis -DVERSION=0.3.0 -DSRCDIR=<Ordner mit CodeAtlas.exe, CodeAtlas.jar, runtime\> -DICON=<CodeAtlas.ico> -DOUTFILE=<Ziel.exe> installer.nsi
Unicode true
ManifestDPIAware true
SetCompressor /SOLID lzma

!define APPNAME "CodeAtlas"
!define UNINSTKEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\CodeAtlas"

Name "${APPNAME}"
OutFile "${OUTFILE}"
InstallDir "$LOCALAPPDATA\Programs\CodeAtlas"
InstallDirRegKey HKCU "Software\CodeAtlas" "InstallDir"
RequestExecutionLevel user
BrandingText "CodeAtlas ${VERSION}"

VIProductVersion "${VERSION}.0"
VIAddVersionKey /LANG=1031 "ProductName" "CodeAtlas"
VIAddVersionKey /LANG=1031 "FileDescription" "CodeAtlas Installationsprogramm"
VIAddVersionKey /LANG=1031 "CompanyName" "CodeAtlas"
VIAddVersionKey /LANG=1031 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=1031 "ProductVersion" "${VERSION}"
VIAddVersionKey /LANG=1031 "LegalCopyright" "CodeAtlas"

!include "MUI2.nsh"
!include "FileFunc.nsh"
!insertmacro GetSize
!define MUI_ICON "${ICON}"
!define MUI_UNICON "${ICON}"
!define MUI_ABORTWARNING
!define MUI_FINISHPAGE_RUN "$INSTDIR\CodeAtlas.exe"
!define MUI_FINISHPAGE_RUN_TEXT "CodeAtlas jetzt starten"

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "German"

Section "CodeAtlas" SecMain
  SectionIn RO
  SetShellVarContext current
  SetOutPath "$INSTDIR"
  ; bei Update: alte Runtime vorher entfernen, damit nichts Altes übrig bleibt
  RMDir /r "$INSTDIR\runtime"
  File "${SRCDIR}\CodeAtlas.exe"
  File "${SRCDIR}\CodeAtlas.jar"
  File "${ICON}"
  File /nonfatal "${SRCDIR}\CodeAtlas.cmd"
  File /nonfatal "${SRCDIR}\LIES-MICH.txt"
  File /r "${SRCDIR}\runtime"

  WriteUninstaller "$INSTDIR\Uninstall.exe"

  CreateDirectory "$SMPROGRAMS\CodeAtlas"
  CreateShortCut "$SMPROGRAMS\CodeAtlas\CodeAtlas.lnk" "$INSTDIR\CodeAtlas.exe" "" "$INSTDIR\CodeAtlas.ico" 0
  CreateShortCut "$SMPROGRAMS\CodeAtlas\CodeAtlas deinstallieren.lnk" "$INSTDIR\Uninstall.exe"
  CreateShortCut "$DESKTOP\CodeAtlas.lnk" "$INSTDIR\CodeAtlas.exe" "" "$INSTDIR\CodeAtlas.ico" 0

  WriteRegStr HKCU "Software\CodeAtlas" "InstallDir" "$INSTDIR"
  WriteRegStr HKCU "${UNINSTKEY}" "DisplayName" "CodeAtlas"
  WriteRegStr HKCU "${UNINSTKEY}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UNINSTKEY}" "Publisher" "CodeAtlas"
  WriteRegStr HKCU "${UNINSTKEY}" "DisplayIcon" "$INSTDIR\CodeAtlas.ico"
  WriteRegStr HKCU "${UNINSTKEY}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${UNINSTKEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKCU "${UNINSTKEY}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
  WriteRegDWORD HKCU "${UNINSTKEY}" "NoModify" 1
  WriteRegDWORD HKCU "${UNINSTKEY}" "NoRepair" 1
  ${GetSize} "$INSTDIR" "/S=0K" $0 $1 $2
  IntFmt $0 "0x%08X" $0
  WriteRegDWORD HKCU "${UNINSTKEY}" "EstimatedSize" "$0"
SectionEnd

Section "Uninstall"
  SetShellVarContext current
  Delete "$DESKTOP\CodeAtlas.lnk"
  RMDir /r "$SMPROGRAMS\CodeAtlas"
  ; nur den eigenen Programmordner löschen (Sicherheitscheck: CodeAtlas.exe muss da sein)
  IfFileExists "$INSTDIR\CodeAtlas.exe" 0 +2
    RMDir /r "$INSTDIR"
  DeleteRegKey HKCU "${UNINSTKEY}"
  DeleteRegKey HKCU "Software\CodeAtlas"
SectionEnd
