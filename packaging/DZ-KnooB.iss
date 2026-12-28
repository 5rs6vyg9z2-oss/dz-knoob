; Install only for the current user; no MSI service or administrator required.
#ifndef AppVersion
  #error AppVersion is required
#endif
#ifndef ImageDir
  #error ImageDir is required
#endif
#ifndef OutputFolder
  #error OutputFolder is required
#endif
[Setup]
AppId={{F30AB8E7-36EB-47C5-9D94-C89892159E79}
AppName=DZ KnooB
AppVersion={#AppVersion}
AppPublisher=DZ
DefaultDirName={localappdata}\Programs\DZ KnooB
DisableDirPage=yes
DefaultGroupName=DZ KnooB
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0.19041
OutputDir={#OutputFolder}
OutputBaseFilename=DZ-KnooB-Setup-{#AppVersion}
SetupIconFile=..\DZ KnooB.ico
UninstallDisplayIcon={app}\DZ KnooB.exe
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
SetupLogging=yes
CloseApplications=yes
RestartApplications=no
Uninstallable=yes
VersionInfoVersion={#AppVersion}

[Languages]
Name: "brazilianportuguese"; MessagesFile: "compiler:Languages\BrazilianPortuguese.isl"

[Files]
Source: "{#ImageDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Tasks]
Name: "desktopicon"; Description: "Criar atalho na área de trabalho"; Flags: checkedonce
Name: "startmenuicon"; Description: "Criar atalho no menu Iniciar"; Flags: checkedonce

[Icons]
Name: "{userprograms}\DZ KnooB\DZ KnooB"; Filename: "{app}\DZ KnooB.exe"; WorkingDir: "{app}"; Tasks: startmenuicon
Name: "{userdesktop}\DZ KnooB"; Filename: "{app}\DZ KnooB.exe"; WorkingDir: "{app}"; Tasks: desktopicon

[Run]
Filename: "{app}\DZ KnooB.exe"; Description: "Abrir DZ KnooB"; Flags: nowait postinstall skipifsilent

; User data lives outside {app}. Never recursively remove the data directory.
#include "Shortcut-Migration.iss"
