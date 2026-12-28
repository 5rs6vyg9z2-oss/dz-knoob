[Code]
procedure NotifyShortcutChanged(EventId: Integer; Flags: Cardinal; Item: String; Unused: Integer);
  external 'SHChangeNotify@shell32.dll stdcall';

var
  ShortcutShell: Variant;
  ShortcutBackupFolder: String;
  ShortcutBackupNumber: Integer;

function SamePath(const Left, Right: String): Boolean;
begin
  Result := CompareText(Left, Right) = 0;
end;

function RecognizedKnoobLink(const Target, Arguments: String): Boolean;
var
  LocalRoot, JavaName, JarPath: String;
begin
  LocalRoot := ExpandConstant('{localappdata}');
  Result := False;
  if Trim(Arguments) = '' then
    Result := SamePath(Target, LocalRoot + '\DZ KnooB\DZ KnooB.exe') or
      SamePath(Target, LocalRoot + '\DZ KnooB (local)\DZ KnooB.exe') or
      SamePath(Target, LocalRoot + '\Programs\DZ KnooB\DZ KnooB.exe');
  if Result then Exit;
  JavaName := ExtractFileName(Target);
  if not (SamePath(JavaName, 'javaw.exe') or SamePath(JavaName, 'java.exe')) then Exit;
  JarPath := LocalRoot + '\DZ KnooB (local)\DZ KnooB.jar';
  Result := CompareText(Trim(Arguments), '-jar "' + JarPath + '"') = 0;
  JarPath := LocalRoot + '\DZ KnooB\DZ KnooB.jar';
  Result := Result or (CompareText(Trim(Arguments), '-jar "' + JarPath + '"') = 0);
end;

procedure RepairKnoobLink(const FileName: String);
var
  Link: Variant;
  Target, Arguments, NewTarget, Backup: String;
begin
  try
    Link := ShortcutShell.CreateShortcut(FileName);
    Target := Link.TargetPath;
    Arguments := Link.Arguments;
    if not RecognizedKnoobLink(Target, Arguments) then Exit;
    NewTarget := ExpandConstant('{app}\DZ KnooB.exe');
    if SamePath(Target, NewTarget) and (Arguments = '') and
      SamePath(Link.WorkingDirectory, ExpandConstant('{app}')) and
      SamePath(Link.IconLocation, NewTarget + ',0') then Exit;
    if not ForceDirectories(ShortcutBackupFolder) then begin
      Log('Atalho preservado: nao foi possivel criar pasta de backup.');
      Exit;
    end;
    ShortcutBackupNumber := ShortcutBackupNumber + 1;
    Backup := ShortcutBackupFolder + '\' + IntToStr(ShortcutBackupNumber) + '-' + ExtractFileName(FileName);
    if not FileCopy(FileName, Backup, True) then begin
      Log('Atalho preservado: nao foi possivel copiar backup.');
      Exit;
    end;
    try
      Link.TargetPath := NewTarget;
      Link.Arguments := '';
      Link.WorkingDirectory := ExpandConstant('{app}');
      Link.IconLocation := NewTarget + ',0';
      Link.Save;
      { Ask Explorer to refresh its cached link without restarting the shell. }
      NotifyShortcutChanged($2000, $2005, FileName, 0);
      Log('Atalho antigo do DZ KnooB atualizado: ' + FileName);
    except
      FileCopy(Backup, FileName, False);
      Log('Falha ao atualizar atalho; restauracao do backup solicitada.');
    end;
  except
    Log('Atalho inacessivel preservado: ' + FileName);
  end;
end;

procedure ScanKnoobLinks(const Folder: String; Depth: Integer);
var
  Item: TFindRec;
begin
  if not DirExists(Folder) then Exit;
  if FindFirst(Folder + '\*', Item) then begin
    try
      repeat
        if (Item.Name <> '.') and (Item.Name <> '..') then begin
          if (Item.Attributes and FILE_ATTRIBUTE_DIRECTORY) <> 0 then begin
            if (Depth > 0) and ((Item.Attributes and $400) = 0) then
              ScanKnoobLinks(Folder + '\' + Item.Name, Depth - 1);
          end else if CompareText(ExtractFileExt(Item.Name), '.lnk') = 0 then
            RepairKnoobLink(Folder + '\' + Item.Name);
        end;
      until not FindNext(Item);
    finally
      FindClose(Item);
    end;
  end;
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep <> ssPostInstall then Exit;
  if not FileExists(ExpandConstant('{app}\DZ KnooB.exe')) then Exit;
  try
    ShortcutShell := CreateOleObject('WScript.Shell');
    ShortcutBackupNumber := 0;
#ifdef ShortcutMigrationBackupRoot
    ShortcutBackupFolder := '{#ShortcutMigrationBackupRoot}';
#else
    ShortcutBackupFolder := ExpandConstant('{localappdata}\DZ KnooB\shortcut-backups\') +
      GetDateTimeString('yyyymmdd-hhnnss-zzz', '-', '-');
#endif
#ifdef ShortcutMigrationTestRoot
    ScanKnoobLinks('{#ShortcutMigrationTestRoot}', 4);
#else
    ScanKnoobLinks(ExpandConstant('{userdesktop}'), 0);
    ScanKnoobLinks(ExpandConstant('{userprograms}'), 4);
    ScanKnoobLinks(ExpandConstant('{userappdata}\Microsoft\Internet Explorer\Quick Launch\User Pinned\TaskBar'), 0);
#endif
  except
    Log('Migracao de atalhos indisponivel; a instalacao continua com os novos atalhos.');
  end;
end;
