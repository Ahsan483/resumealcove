; Installer for the free apps. Run build.ps1 instead of this file.
#ifndef AppName
  #error Pass /DAppName, /DAppId and /DAppVersion
#endif
#define Page "https://www.codeprojectsofficial.com/tools/" + Lowercase(AppName)

[Setup]
AppId={#AppId}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher=Code Projects
AppPublisherURL={#Page}
AppSupportURL={#Page}
AppUpdatesURL={#Page}
VersionInfoVersion={#AppVersion}
; For the current user only, so no administrator is needed.
PrivilegesRequired=lowest
DefaultDirName={autopf}\{#AppName}
DisableProgramGroupPage=yes
DisableDirPage=auto
OutputDir=out
OutputBaseFilename={#AppName}Setup
SetupIconFile=icons\{#AppName}.ico
UninstallDisplayIcon={app}\{#AppName}.exe
UninstallDisplayName={#AppName}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=yes

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[InstallDelete]
; File names change with each version.
Type: filesandordirs; Name: "{app}\www"
; The apps had other names until 29 December 2026.
#if AppName == "PayslipAlcove"
  #define FirstName "PayslipDesk"
#endif
#if AppName == "ResumeAlcove"
  #define FirstName "ApplyDesk"
#endif
#if AppName == "PDFAlcove"
  #define FirstName "PagesDesk"
#endif
#if AppName == "ColorAlcove"
  #define FirstName "ColorxChange"
#endif
#ifdef FirstName
Type: files; Name: "{app}\{#FirstName}.*"
Type: files; Name: "{autoprograms}\{#FirstName}.lnk"
Type: files; Name: "{autodesktop}\{#FirstName}.lnk"
#endif

[Files]
Source: "app\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\{#AppName}"; Filename: "{app}\{#AppName}.exe"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppName}.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\{#AppName}.exe"; Description: "{cm:LaunchProgram,{#AppName}}"; Flags: nowait postinstall skipifsilent
