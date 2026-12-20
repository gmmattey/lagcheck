; Instalador do Lagcheck para Windows (WinUI 3). Gerado por scripts/build-installer.ps1.
; Sem assinatura de código: o SmartScreen pode avisar de fornecedor desconhecido.
#ifndef AppVersion
  #error Informe /DAppVersion=X.Y.Z
#endif
; Caminhos com espaço chegam por variável de ambiente (o ISCC não aceita /D com espaços de forma confiável).
#define SourceDir GetEnv("LAGCHECK_PKG_APP")
#define OutputDir GetEnv("LAGCHECK_PKG_OUT")
#define IconFile GetEnv("LAGCHECK_PKG_ICON")
#if SourceDir == "" || OutputDir == "" || IconFile == ""
  #error Defina LAGCHECK_PKG_APP, LAGCHECK_PKG_OUT e LAGCHECK_PKG_ICON
#endif

[Setup]
AppId={{6F1B7C52-3E0A-4D55-9C1F-5A2B8E4D7A31}
AppName=Lagcheck
AppVersion={#AppVersion}
AppPublisher=Lagcheck
DefaultDirName={autopf}\LagCheck
DefaultGroupName=Lagcheck
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir={#OutputDir}
OutputBaseFilename=LagCheck-Windows-{#AppVersion}-x64-setup
SetupIconFile={#IconFile}
UninstallDisplayIcon={app}\LagCheck.WinUI.exe
Compression=lzma2/normal
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes

[Languages]
Name: "brazilianportuguese"; MessagesFile: "compiler:Languages\BrazilianPortuguese.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"
Name: "spanish"; MessagesFile: "compiler:Languages\Spanish.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; Flags: unchecked

[InstallDelete]
; O motor é carregado por "lib\*": jar de versão antiga deixado para trás repetiria classes.
Type: filesandordirs; Name: "{app}\engine"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: recursesubdirs createallsubdirs ignoreversion

[Icons]
Name: "{autoprograms}\Lagcheck"; Filename: "{app}\LagCheck.WinUI.exe"
Name: "{autodesktop}\Lagcheck"; Filename: "{app}\LagCheck.WinUI.exe"; Tasks: desktopicon

[Registry]
; Registro por usuário (sem administrador; PrivilegesRequired=lowest) para links lagcheck://vs?...
Root: HKCU; Subkey: "Software\Classes\lagcheck"; ValueType: string; ValueName: ""; ValueData: "URL:Lagcheck Protocol"; Flags: uninsdeletekey
Root: HKCU; Subkey: "Software\Classes\lagcheck"; ValueType: string; ValueName: "URL Protocol"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\lagcheck\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: """{app}\LagCheck.WinUI.exe"",0"
Root: HKCU; Subkey: "Software\Classes\lagcheck\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\LagCheck.WinUI.exe"" ""%1"""

[Run]
Filename: "{app}\LagCheck.WinUI.exe"; Description: "{cm:LaunchProgram,Lagcheck}"; Flags: nowait postinstall skipifsilent

[CustomMessages]
brazilianportuguese.OldFound=Encontramos uma versão anterior do Lagcheck neste computador.%n%nPara não ficar com duas cópias do app, vamos removê-la agora. Suas configurações e seu histórico são mantidos.%n%nO Windows pode pedir permissão de administrador para isso. Remover a versão anterior?
english.OldFound=We found a previous version of Lagcheck on this computer.%n%nTo avoid keeping two copies of the app, we will remove it now. Your settings and history are kept.%n%nWindows may ask for administrator permission to do this. Remove the previous version?
spanish.OldFound=Encontramos una versión anterior de Lagcheck en este equipo.%n%nPara no tener dos copias de la app, la vamos a quitar ahora. Tus ajustes y tu historial se conservan.%n%nWindows puede pedir permiso de administrador para esto. ¿Quitar la versión anterior?

[Code]
// A versão 0.1.x (Compose Desktop) foi instalada como pacote MSI e fica em %LOCALAPPDATA%\LagCheck.
// Só entram na remoção entradas MSI chamadas "LagCheck" cuja pasta de instalação é essa. O desinstalador do
// MSI remove a pasta do app inteira, inclusive os arquivos de dados do jogador gravados ali
// (history-v1.json, history-v2.json, ui_settings.json, window_settings.json e logs). Todos esses dados
// são salvos antes do msiexec e restaurados apenas quando não houver um arquivo mais novo no destino.
// Os dados em %APPDATA%\LagCheck (catálogo, biblioteca, favoritos, Raio-X, preferências) ficam fora do pacote.
type
  TUserBackupEntry = record
    FileName: String;
    BackupPath: String;
    WriteHigh: DWORD;
    WriteLow: DWORD;
  end;
  TUserBackupList = array of TUserBackupEntry;

function OldInstallDir(): String;
begin
  Result := ExpandConstant('{localappdata}\LagCheck');
end;

function IsNewerOrEqualFileTime(DestHigh, DestLow, SrcHigh, SrcLow: DWORD): Boolean;
begin
  Result := (DestHigh > SrcHigh) or ((DestHigh = SrcHigh) and (DestLow >= SrcLow));
end;

function BackupListContains(const Backups: TUserBackupList; const FileName: String): Boolean;
var
  I: Integer;
begin
  Result := False;
  for I := 0 to GetArrayLength(Backups) - 1 do
  begin
    if CompareText(Backups[I].FileName, FileName) = 0 then
    begin
      Result := True;
      Exit;
    end;
  end;
end;

procedure CollectPatternBackups(
  const SourceDir, BackupDir, Pattern: String;
  var Backups: TUserBackupList);
var
  FindRec: TFindRec;
  SrcPath, DstPath: String;
  N: Integer;
begin
  if not FindFirst(SourceDir + '\' + Pattern, FindRec) then Exit;
  try
    repeat
      if (FindRec.Name = '.') or (FindRec.Name = '..') then Continue;
      if (FindRec.Attributes and FILE_ATTRIBUTE_DIRECTORY) <> 0 then Continue;
      if BackupListContains(Backups, FindRec.Name) then Continue;
      SrcPath := SourceDir + '\' + FindRec.Name;
      DstPath := BackupDir + '\' + FindRec.Name;
      if FileCopy(SrcPath, DstPath, False) then
      begin
        N := GetArrayLength(Backups);
        SetArrayLength(Backups, N + 1);
        Backups[N].FileName := FindRec.Name;
        Backups[N].BackupPath := DstPath;
        Backups[N].WriteHigh := FindRec.LastWriteTime.dwHighDateTime;
        Backups[N].WriteLow := FindRec.LastWriteTime.dwLowDateTime;
        Log(Format('Backup de dados do jogador: %s', [FindRec.Name]));
      end;
    until not FindNext(FindRec);
  finally
    FindClose(FindRec);
  end;
end;

procedure CollectOld(Root: Integer; var Codes: TArrayOfString);
var
  Names: TArrayOfString;
  I, N: Integer;
  Base, Display, Uninstall, Location: String;
begin
  Base := 'Software\Microsoft\Windows\CurrentVersion\Uninstall';
  if not RegGetSubkeyNames(Root, Base, Names) then Exit;
  for I := 0 to GetArrayLength(Names) - 1 do
  begin
    if (Length(Names[I]) < 3) or (Names[I][1] <> '{') then Continue;
    if not RegQueryStringValue(Root, Base + '\' + Names[I], 'DisplayName', Display) then Continue;
    if Display <> 'LagCheck' then Continue;
    if not RegQueryStringValue(Root, Base + '\' + Names[I], 'UninstallString', Uninstall) then Continue;
    if Pos('msiexec.exe /x{', Lowercase(Uninstall)) <> 1 then Continue;
    if not RegQueryStringValue(Root, Base + '\' + Names[I], 'InstallLocation', Location) then Continue;
    if CompareText(RemoveBackslashUnlessRoot(Location), OldInstallDir()) <> 0 then Continue;
    N := GetArrayLength(Codes);
    SetArrayLength(Codes, N + 1);
    Codes[N] := Names[I];
  end;
end;

procedure RemoveOldVersion();
var
  Codes, Seen: TArrayOfString;
  Backups: TUserBackupList;
  I, J, N, ResultCode: Integer;
  Duplicate, ShouldRestore: Boolean;
  InstallDir, BackupDir, DestFile: String;
  DestRec: TFindRec;
begin
  if ExpandConstant('{param:KeepOld|0}') = '1' then
  begin
    Log('Remoção da versão anterior ignorada (/KeepOld=1).');
    Exit;
  end;
  CollectOld(HKLM64, Codes);
  CollectOld(HKLM32, Codes);
  for I := 0 to GetArrayLength(Codes) - 1 do
  begin
    Duplicate := False;
    for J := 0 to GetArrayLength(Seen) - 1 do
      if CompareText(Seen[J], Codes[I]) = 0 then Duplicate := True;
    if not Duplicate then
    begin
      N := GetArrayLength(Seen);
      SetArrayLength(Seen, N + 1);
      Seen[N] := Codes[I];
    end;
  end;
  if GetArrayLength(Seen) = 0 then
  begin
    Log('Nenhuma versão anterior (MSI) encontrada.');
    Exit;
  end;
  Log(Format('Versões anteriores encontradas: %d', [GetArrayLength(Seen)]));
  if MsgBox(CustomMessage('OldFound'), mbConfirmation, MB_YESNO) <> IDYES then Exit;
  // O MSI antigo apaga toda a pasta %LOCALAPPDATA%\LagCheck: preserva todos os dados do jogador ali.
  InstallDir := OldInstallDir();
  BackupDir := ExpandConstant('{tmp}\user_data_backup');
  ForceDirectories(BackupDir);
  CollectPatternBackups(InstallDir, BackupDir, '*.json', Backups);
  CollectPatternBackups(InstallDir, BackupDir, '*.log', Backups);
  CollectPatternBackups(InstallDir, BackupDir, '*.properties', Backups);
  for I := 0 to GetArrayLength(Seen) - 1 do
  begin
    // runas: o MSI antigo foi registrado para toda a máquina, então remover pede elevação.
    if ShellExec('runas', 'msiexec.exe', '/x ' + Seen[I] + ' /passive /norestart', '', SW_SHOWNORMAL, ewWaitUntilTerminated, ResultCode) then
      Log(Format('msiexec /x %s terminou com código %d', [Seen[I], ResultCode]))
    else
      Log(Format('Não foi possível iniciar a remoção de %s (erro %d)', [Seen[I], ResultCode]));
  end;
  if GetArrayLength(Backups) > 0 then
  begin
    ForceDirectories(InstallDir);
    for I := 0 to GetArrayLength(Backups) - 1 do
    begin
      if not FileExists(Backups[I].BackupPath) then Continue;
      DestFile := InstallDir + '\' + Backups[I].FileName;
      ShouldRestore := True;
      if FileExists(DestFile) then
      begin
        if FindFirst(DestFile, DestRec) then
        begin
          try
            if IsNewerOrEqualFileTime(
              DestRec.LastWriteTime.dwHighDateTime,
              DestRec.LastWriteTime.dwLowDateTime,
              Backups[I].WriteHigh,
              Backups[I].WriteLow) then
            begin
              ShouldRestore := False;
              Log(Format('%s já existe no destino com data igual ou mais nova; preservado.', [Backups[I].FileName]));
            end;
          finally
            FindClose(DestRec);
          end;
        end;
      end;
      if ShouldRestore then
      begin
        if FileCopy(Backups[I].BackupPath, DestFile, False) then
          Log(Format('%s restaurado.', [Backups[I].FileName]))
        else
          Log(Format('Não foi possível restaurar %s.', [Backups[I].FileName]));
      end;
    end;
  end;
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssInstall then RemoveOldVersion();
end;
