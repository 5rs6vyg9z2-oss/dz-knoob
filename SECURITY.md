# Segurança

Credenciais e sessões pertencem ao usuário Windows que as criou. A aplicação mantém a verificação de revogação no logout e não restaura uma sessão cujo identificador diverge do registro de autorização.

O login lembrado abre o painel sem consultar a rede e preserva o modo e o aparelho escolhidos. A conexão com o Spotify acontece depois, em segundo plano.

Problemas de segurança podem ser informados a dzd2711@outlook.com. Envie passos de reprodução com dados fictícios; nunca envie tokens, senhas ou arquivos de sessão.

Os testes reduzem riscos conhecidos, mas não garantem ausência de vulnerabilidades.