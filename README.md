# DZ KnooB

Controle de música e áudio por aplicativo no Windows, usando o knob do teclado ou botões configuráveis do teclado e do mouse.

O projeto nasceu para controlar o Spotify sem alterar o volume geral do computador. Hoje também permite escolher players locais, ajustar o áudio de jogos e Discord, e alternar entre os perfis Música, Jogos e Trabalho.

## O que funciona

- Assistente na primeira abertura do painel para reconhecer os sinais do knob ou escolher três teclas. Pode ser reaberto em **Seus ajustes → Configurar knob ou atalhos**.
- Spotify Premium pela API oficial: volume, pausa, retomada, faixas e seleção de aparelho.
- Controle local do áudio por aplicativo, inclusive sem internet. Os comandos de reprodução dependem do suporte do player aos controles de mídia do Windows.
- Perfis de controles, biblioteca de playlists, player e volume na interface.
- Personalização de cores, avatares e iluminação decorativa.
- Execução na bandeja e sessão lembrada até sair da conta.

## Instalar

Baixe o instalador Windows x64 com Java incluído em [Releases](https://github.com/5rs6vyg9z2-oss/dz-knoob/releases/latest). Escolha o arquivo EXE; o ZIP de código-fonte não instala o aplicativo. Confira também o arquivo SHA256SUMS.txt da mesma Release.

A edição EXE precisa de instalação manual das próximas versões e não é atualizada pela Store. A edição da [Microsoft Store](https://apps.microsoft.com/detail/9N7CR2Q2DSRK) segue seu próprio ciclo de certificação e pode ter outra versão.

## Compilar e executar

É necessário Windows 10 ou 11, Java 17 ou superior e Maven.

```powershell
mvn -B -ntp "-Dmaven.repo.local=.m2" package
java -jar "target/DZ KnooB.jar"
```

Também é possível executar `DZ KnooB.cmd` depois da compilação. Cada usuário configura sua própria autorização OAuth. O repositório não contém contas, tokens, sessões nem chaves de assinatura.

Para distribuir um pacote com entrada direta pelo navegador, compile com o Client ID público do aplicativo: `mvn -B -ntp "-Dmaven.repo.local=.m2" "-Dspotify.clientId=CLIENT_ID_DO_KNOOB" package`. O identificador será incluído em `app-version.properties`; não use Client Secret nessa propriedade. Sem configuração válida, a tela informa a indisponibilidade da conexão Spotify e mantém o controle local disponível. O usuário final autoriza a própria conta no navegador, sem criar um aplicativo no Developer Dashboard.

O botão Spotify abre o consentimento por PKCE e oferece **Abrir navegador** e **Copiar link** enquanto aguarda a autorização. A opção Google separada saiu da tela inicial; as formas de entrada na conta Spotify são escolhidas no próprio site do Spotify. O acesso geral à API ainda depende do nível e da aprovação do aplicativo no Spotify.

A integração do Spotify depende das permissões concedidas ao aplicativo no Spotify Developer Dashboard. Ter Premium não elimina as restrições de acesso do próprio Spotify.

## Organização

`src/main/java/pessoal/spotify` contém a aplicação Swing, os controles nativos, integrações e verificações de segurança. `src/main/resources` contém ícones e avatares. `packaging` reúne scripts de distribuição e testes adicionais.

Em desenvolvimento, as preferências ficam em `config` ao lado do projeto. Na instalação, ficam em `%LOCALAPPDATA%\DZ KnooB`. Dados sensíveis usam a proteção DPAPI do usuário Windows e permissões locais restritas.

## Testes

Execute os testes em uma pasta vazia para não misturar dados fictícios com sua configuração. Alguns testes exigem uma sessão interativa do Windows e não funcionam no Linux.

```powershell
java -jar "CAMINHO/target/DZ KnooB.jar" --security-test
java -jar "CAMINHO/target/DZ KnooB.jar" --session-verify
java -jar "CAMINHO/target/DZ KnooB.jar" --work-mode-test
java -jar "CAMINHO/target/DZ KnooB.jar" --rate-limit-test
```

Os arquivos `Verify-*.java` em `packaging` verificam cenários específicos, como troca de aparelho, pop-up na bandeja e sincronização do volume.

## Limitações conhecidas

No modo Premium, o knob usa a API oficial também após falhas de rede: não alterna automaticamente para o áudio do Windows. O modo local continua disponível por escolha explícita. Sem internet, com autorização revogada ou durante um bloqueio do Spotify, os comandos de API podem ficar indisponíveis.

A captura de teclado e mouse é renovada a cada cinco segundos para recuperar hooks removidos silenciosamente pelo Windows, sem simular teclas. O estado dos botões é preservado. Isso não oferece garantia de captura na tela segura do Windows nem impede perda de eventos durante falhas do sistema.

A mudança de aparelho é detectada por consultas à API do Spotify. O monitor compartilha respostas entre os widgets e consulta a cada 5 segundos com o painel aberto, 10 segundos na bandeja e 30 segundos com reprodução pausada ou inativa. A resposta da rede e os limites do Spotify podem aumentar esse tempo; um erro 429 respeita o prazo informado pelo servidor.

Janelas sempre no topo não se sobrepõem à tela segura de permissões do Windows. Players de navegador podem compartilhar a sessão de áudio entre abas. O efeito RGB é decorativo e não analisa a música.

Na inicialização, o app define uma pasta privada `config/ipc` para os sockets internos do Java, antes de criar qualquer cliente HTTP. Isso evita depender de um `TEMP` redirecionado pelo programa que abriu o KnooB. O teste `packaging/Verify-Loopback.java` verifica o Selector, o cliente HTTP e uma resposta inteiramente local, sem acessar o Spotify.

## Segurança e privacidade

Não envie `config`, `logs`, `.env`, credenciais, chaves ou instaladores internos em commits ou issues. O `.gitignore` cobre esses arquivos; ele não remove informações de um histórico já publicado.

Para relatar um problema de segurança, use o contato de suporte `dzd2711@outlook.com` sem publicar tokens, arquivos de sessão ou dados da conta.

Este repositório contém o código da versão de desenvolvimento. A versão disponível na Microsoft Store pode ser diferente.
## Manutenção

O EXE 1.4.16 usa Inno Setup em modo por usuário (`PrivilegesRequired=lowest`), sem MSI/Windows Installer e sem solicitar administrador. Isso elimina a dependência que produzia o erro MSI 2503; políticas corporativas, antivírus ou falta de espaço ainda podem impedir a instalação. O Java continua incluído. O instalador cria log automático na pasta temporária do usuário.

Compile com `packaging/Build-Exe.ps1 -JdkRoot <JDK> -InnoCompiler <ISCC.exe>` (Inno Setup 6.4.3 ou compatível). A imagem do aplicativo continua sendo gerada pelo jpackage, mas o EXE é empacotado pelo Inno Setup. As ferramentas ficam fora do Git.

Os binários são instalados em `%LOCALAPPDATA%\Programs\DZ KnooB`, separados dos dados em `%LOCALAPPDATA%\DZ KnooB`. Atualizações preservam configurações e sessões; a desinstalação remove apenas os arquivos instalados. O instalador MSI antigo não é desinstalado automaticamente, para não depender do Windows Installer que pode estar com falha. Seu registro antigo pode permanecer em Aplicativos instalados; os novos atalhos abrem a instalação atual.

O instalador EXE 1.4.17 também migra atalhos antigos do usuário na área de trabalho, menu Iniciar e barra de tarefas. Reconhece somente destinos conhecidos do DZ KnooB e a chamada simples `javaw -jar` para o JAR das instalações antigas. Atalhos desconhecidos, da Store ou com argumentos adicionais são preservados. Antes da alteração, cria uma cópia em `%LOCALAPPDATA%\DZ KnooB\shortcut-backups`; se o backup falhar, preserva o atalho. Notifica o Explorer para atualizar o destino em cache, sem reiniciá-lo. O teste `packaging/Test-Shortcut-Migration.ps1` executa essa migração em atalhos isolados, verifica os backups e confirma que uma segunda execução não repete alterações.

Veja [ARQUITETURA.md](ARQUITETURA.md) para localizar cada responsabilidade. Use `packaging/Format-Code.ps1` para padronizar os fontes e `packaging/Test-Code.ps1` para compilar e executar os testes em ambiente isolado.
