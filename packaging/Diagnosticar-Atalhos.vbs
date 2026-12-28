Option Explicit
' Read-only inspection. Writes only the report; never changes or runs shortcuts.
Dim fs, sh, report, output, base, currentExe, count, scanRoot
Set fs = CreateObject("Scripting.FileSystemObject")
Set sh = CreateObject("WScript.Shell")
base = fs.GetParentFolderName(WScript.ScriptFullName)
output = fs.BuildPath(base, "Relatorio-atalhos.txt")
If WScript.Arguments.Named.Exists("Saida") Then output = WScript.Arguments.Named("Saida")
Set report = fs.CreateTextFile(output, True, True)
count = 0
currentExe = sh.ExpandEnvironmentStrings("%LOCALAPPDATA%\Programs\DZ KnooB\DZ KnooB.exe")
report.WriteLine "DZ KnooB - diagnostico de atalhos"
report.WriteLine "Coleta: " & Now
report.WriteLine "Este teste nao abre o app e nao altera atalhos, contas ou configuracoes."
report.WriteLine "Conteudo de sessoes, credenciais e argumentos dos atalhos nao e coletado."
report.WriteLine ""
If WScript.Arguments.Named.Exists("Pasta") Then
    scanRoot = WScript.Arguments.Named("Pasta")
    Scan scanRoot, 0
Else
    Installed sh.ExpandEnvironmentStrings("%LOCALAPPDATA%\Programs\DZ KnooB")
    Installed sh.ExpandEnvironmentStrings("%LOCALAPPDATA%\DZ KnooB")
    Installed sh.ExpandEnvironmentStrings("%LOCALAPPDATA%\DZ KnooB (local)")
    Scan sh.SpecialFolders("Desktop"), 0
    Scan sh.SpecialFolders("Programs"), 3
    Scan sh.SpecialFolders("AllUsersPrograms"), 3
    Scan sh.ExpandEnvironmentStrings("%APPDATA%\Microsoft\Internet Explorer\Quick Launch\User Pinned\TaskBar"), 0
End If
report.WriteLine "Atalhos inspecionados: " & count
report.WriteLine "ALVO_AUSENTE indica arquivo de destino inexistente."
report.WriteLine "ALVO_DIFERENTE indica outra instalacao; nao prova, sozinho, que ela esteja quebrada."
report.WriteLine "Se o alvo existe mas o clique da barra falha, comparar abertura direta, janela oculta e cache do Explorer."
report.Close
If InStr(LCase(WScript.FullName), "cscript.exe") > 0 Then
    WScript.Echo "Relatorio criado: " & output
Else
    MsgBox "Diagnostico concluido. Envie o arquivo Relatorio-atalhos.txt que foi criado nesta pasta.", vbInformation, "DZ KnooB"
End If

Function SafePath(value)
    Dim text, re
    text = Replace(CStr(value), sh.ExpandEnvironmentStrings("%USERPROFILE%"), "%USERPROFILE%", 1, -1, vbTextCompare)
    Set re = New RegExp
    re.Pattern = "[A-Za-z]:\\Users\\[^\\]+"
    re.Global = True
    re.IgnoreCase = True
    SafePath = re.Replace(text, "<OUTRO_USUARIO>")
End Function

Sub Installed(folder)
    Dim cfg, stream, line, re
    report.WriteLine "Instalacao: " & SafePath(folder)
    report.WriteLine "Executavel existe: " & fs.FileExists(fs.BuildPath(folder, "DZ KnooB.exe"))
    report.WriteLine "Java incluido existe: " & fs.FileExists(fs.BuildPath(folder, "runtime\bin\java.exe"))
    cfg = fs.BuildPath(folder, "app\DZ KnooB.cfg")
    If fs.FileExists(cfg) Then
        Set re = New RegExp
        re.Pattern = "^java-options=-Djpackage\.app-version=([0-9]+\.[0-9]+\.[0-9]+)$"
        Set stream = fs.OpenTextFile(cfg, 1)
        Do Until stream.AtEndOfStream
            line = Trim(stream.ReadLine)
            If re.Test(line) Then report.WriteLine "Versao: " & re.Execute(line)(0).SubMatches(0)
        Loop
        stream.Close
    End If
    report.WriteLine ""
End Sub

Sub Scan(folder, depth)
    Dim directory, file, child
    If Not fs.FolderExists(folder) Then Exit Sub
    On Error Resume Next
    Set directory = fs.GetFolder(folder)
    If Err.Number <> 0 Then
        report.WriteLine "Pasta inacessivel: " & SafePath(folder)
        Err.Clear
        Exit Sub
    End If
    For Each file In directory.Files
        If LCase(fs.GetExtensionName(file.Name)) = "lnk" Then Inspect file.Path
    Next
    If depth > 0 Then
        For Each child In directory.SubFolders
            If (child.Attributes And 1024) = 0 Then Scan child.Path, depth - 1
        Next
    End If
    On Error GoTo 0
End Sub

Sub Inspect(path)
    Dim link, target, working, relevant, re, matches, jar
    On Error Resume Next
    Set link = sh.CreateShortcut(path)
    If Err.Number <> 0 Then
        Err.Clear
        Exit Sub
    End If
    target = link.TargetPath
    working = link.WorkingDirectory
    relevant = InStr(LCase(path & target & link.Arguments), "knoob") > 0
    If Not relevant Then Exit Sub
    count = count + 1
    report.WriteLine "Atalho: " & SafePath(path)
    report.WriteLine "Destino: " & SafePath(target)
    report.WriteLine "Pasta de trabalho: " & SafePath(working)
    If Len(target) = 0 Or InStr(target, "shell:") = 1 Then
        report.WriteLine "Resultado: ALVO_GERENCIADO_PELO_WINDOWS (inspecao de arquivo nao se aplica)"
    ElseIf Not fs.FileExists(target) Then
        report.WriteLine "Resultado: ALVO_AUSENTE"
    ElseIf StrComp(target, currentExe, vbTextCompare) = 0 Then
        report.WriteLine "Resultado: ALVO_ATUAL"
    Else
        report.WriteLine "Resultado: ALVO_DIFERENTE_DA_INSTALACAO_ATUAL"
    End If
    If Len(working) > 0 And Not fs.FolderExists(working) Then report.WriteLine "Detalhe: PASTA_DE_TRABALHO_AUSENTE"
    If LCase(fs.GetFileName(target)) = "javaw.exe" Or LCase(fs.GetFileName(target)) = "java.exe" Then
        report.WriteLine "Detalhe: JAVA_EXTERNO (nao usa o launcher com Java incluido)"
        Set re = New RegExp
        re.IgnoreCase = True
        re.Pattern = "-jar\s+""([^""]+)""|-jar\s+(\S+)"
        Set matches = re.Execute(link.Arguments)
        If matches.Count > 0 Then
            jar = matches(0).SubMatches(0)
            If Len(jar) = 0 Then jar = matches(0).SubMatches(1)
            report.WriteLine "JAR: " & SafePath(jar)
            report.WriteLine "JAR existe: " & fs.FileExists(jar)
        End If
    End If
    report.WriteLine ""
    On Error GoTo 0
End Sub
