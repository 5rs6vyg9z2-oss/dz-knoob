# Como o código está organizado

O aplicativo usa Java 17, Swing para a interface e JNA para recursos do Windows. As classes ficam em `pessoal.spotify` para manter compatibilidade com o empacotamento e os testes existentes.

| Área | Arquivos principais | Responsabilidade |
| --- | --- | --- |
| Inicialização | `Main`, `AppPaths`, `AppLifecycle` | Iniciar o app, escolher pastas, manter instância única e encerrar recursos. |
| Acesso | `LoginDialog`, `AppAccess`, `RememberedLogin`, `SecureFiles` | Sessão, revogação, proteção DPAPI e permissões dos arquivos. |
| Controles | `KeyboardHook`, `KeyRouter`, `ClickSequence`, `CoalescedVolume` | Interpretar botões e giros sem bloquear o callback nativo. |
| Destino dos comandos | `ControlMode`, `PlayerRouting`, `LocalPlayers` | Escolher API ou controle local sem enviar ações ao player errado. |
| Spotify | `SpotifyApi`, `SpotifyClient`, `OAuthCallback`, `OAuthTokens` | Autorização, pedidos HTTP, reprodução e abertura do cliente. |
| Consultas e limites | `RequestMetrics`, `RequestMetricsPanel`, `RateLimitSelfTest` | Histórico sem dados de conta, Retry-After e diagnóstico de cotas. |
| Interface | `ControlPanel`, `LivePlayerPanel`, `VolumePanel`, `PlayersPanel` | Exibir estado e receber ações; rede executa fora da thread gráfica. |
| Playlists e modos | `PlaylistLibrary`, `PlaylistRecovery`, `WorkMode`, `GameSwitch` | Biblioteca e transições entre Música, Jogos e Trabalho. |
| Aparência | `UiKit`, `Appearance`, `ThemePalette`, `ProfilePhotoPicker` | Componentes, paletas, imagens e preferências visuais. |
| Distribuição | `AppUpdater`, `UpdatePanel`, `packaging` | Verificação de atualização e preparação dos pacotes. |

## Fluxo de um comando

1. O hook identifica a tecla e coloca o evento na fila.
2. O dispatcher distingue giro, toque ou pressão longa.
3. `ControlMode` escolhe controle local ou API autorizada.
4. A operação valida a sessão de acesso antes de alterar o destino.
5. A interface recebe o resultado pela thread do Swing.

Não repetir automaticamente um comando após falha de rede: a primeira tentativa pode ter sido executada, e repetir pode pular duas músicas.

## Consultas automáticas

Player, volume e monitor compartilham respostas recentes. Os intervalos são 5 segundos com o painel aberto, 10 segundos na bandeja e 30 segundos com reprodução pausada ou inativa. Comandos do usuário não aguardam essa cadência. A barra de progresso avança pelo relógio local.

`Retry-After` deve ser respeitado mesmo após reiniciar. A seleção explícita de controle local não consulta a API para verificar o plano.

## Regras para alterações

- Use nomes que indiquem ação ou responsabilidade e blocos explícitos em condições e laços.
- Prefira funções pequenas para validar, converter, persistir e executar; evite misturar essas etapas.
- Preserve o formato dos arquivos de configuração e a revogação da sessão.
- Nunca coloque credenciais ou dados reais em testes. Use diretórios temporários e dependências injetadas.
- Não mova rede, leitura pesada de imagens ou descoberta de processos para a thread gráfica.
- Mantenha licenças e atribuições. Endereços funcionais do site e metadados de hospedagem não são textos decorativos.
- `packaging/*.cjs` são ferramentas históricas de migração: não fazem parte da execução do app e não devem ser executadas para compilar a versão atual.

## Comandos de manutenção

Com JDK 21 para o formatador (o aplicativo continua compatível com Java 17):

```powershell
./packaging/Format-Code.ps1
./packaging/Format-Code.ps1 -Check
./packaging/Test-Code.ps1
```

Os testes exigem Windows para DPAPI e recursos nativos. A suíte cria uma pasta própria em `target` e não usa a configuração real do usuário.