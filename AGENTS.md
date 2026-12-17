# Publicações do DZ KnooB

- Quando o usuário pedir publicação no GitHub, publicar o código e uma Release com o instalador EXE da mesma versão e SHA256SUMS.txt.
- Nunca anunciar download antes de confirmar que a Release e seus anexos foram publicados.
- Uma solicitação para atualizar tudo inclui GitHub e envio para certificação na Microsoft Store; somente GitHub não autoriza modificar a Store.
- Não publicar config, logs, tokens, sessões, identidade privada da Store, chaves de assinatura nem diretórios de testes.
- Não guardar senhas ou credenciais de navegador em documentação. Uma nova autenticação pode ser necessária.
- Antes de gerar o instalador, conferir versão, JAR, testes e ausência de dados pessoais. Incluir Java redistribuível e avisos de terceiros.
- O instalador EXE externo não é atualizado automaticamente pela Microsoft Store. Informar se não houver assinatura digital.
- O projeto de trabalho fica em ../projeto-docker-volume/java. Este repositório separado é a cópia preparada para publicação. Não publicar o Git da pasta pai.

## Referência de distribuição

Release publicada: v1.4.13, baseada no commit a9ebc731d509c41096239b45deda75afbb236877.
Página: https://github.com/5rs6vyg9z2-oss/dz-knoob/releases/tag/v1.4.13
Arquivo: DZ-KnooB-Setup-1.4.13.exe
SHA-256: 07ac3654d0e224adce5f449737f565ba54a438eed21ed57d65d8011d41b318c5

Microsoft Store: produto 9N7CR2Q2DSRK. O MSIX 1.4.13.0 foi preparado; o envio ficou pendente de autenticação em 15/12/2026. Verificar o estado atual antes de afirmar publicação.
