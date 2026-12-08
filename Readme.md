# SUAP Grade Notifier (IFMA + celular)

O SUAP não avisa o estudante quando uma nota é lançada. Este projeto verifica o boletim do SUAP do **IFMA** periodicamente, rodando no seu PC Windows, e manda uma **notificação para o seu celular** (pelo app [ntfy](https://ntfy.sh)) quando algo muda.

> Fork adaptado do projeto original (feito para o IFSP + notificação do Windows). Aqui o domínio é `suap.ifma.edu.br` e o aviso vai para o celular.

## O que é notificado

- Nota nova ou alterada em uma avaliação (o detalhamento do botão "Detalhar": A1, A2, Prova…)
- Mudança nas médias do boletim (N1, MD, NAF, MFD)
- Mudança de situação (ex.: Cursando → Aprovado)
- Novas faltas

Várias mudanças na mesma verificação viram uma única notificação. Tocar nela abre o boletim no navegador do celular.

## Como funciona

- O verificador roda no seu **PC Windows**, agendado pelo Agendador de Tarefas (ao entrar no Windows e a cada 30 minutos). O PC precisa estar ligado na hora da verificação — se ficar desligado, a checagem acontece na próxima vez que ele estiver ligado.
- O login do SUAP é protegido por reCAPTCHA, que só um navegador real resolve. Por isso, **apenas o login** é feito pelo Edge, numa janela posicionada fora da tela que fecha sozinha em poucos segundos. Isso só acontece quando a sessão expira.
- Com a sessão aberta, o boletim e as páginas de "Detalhar" são lidos por requisições HTTP diretas, sem navegador (cerca de 2 segundos por verificação).
- As notas lidas são comparadas com as da verificação anterior. As disciplinas são identificadas pelo número do diário e as avaliações pela etapa e sigla, então novas linhas no boletim não confundem a comparação.
- Quando há mudança, o PC faz um POST ao ntfy e o seu celular recebe o push.

## Requisitos

- Windows 10 ou 11 com o Microsoft Edge (já vem instalado) — usado só para o login.
- Python 3.11 ou mais recente ([python.org](https://www.python.org/downloads/) ou `winget install Python.Python.3.14`)
- Uma conta de estudante no [SUAP do IFMA](https://suap.ifma.edu.br)
- O app **ntfy** no celular ([Android](https://play.google.com/store/apps/details?id=io.heckel.ntfy) / [iOS](https://apps.apple.com/us/app/ntfy/id1625396347))

## Instalação

**1. No celular:** instale o app ntfy. (Você vai assinar o tópico depois do passo 2, que mostra o nome dele.)

**2. No PC, no PowerShell:**

```powershell
git clone <este-repositório>.git
cd suap-grade-notifier
powershell -ExecutionPolicy Bypass -File scripts\install.ps1
```

O instalador:

1. cria um ambiente Python em `%LOCALAPPDATA%\suap-notifier`;
2. pede sua matrícula, sua senha e um **tópico do ntfy** (ele sugere um nome aleatório — pode aceitar), faz um login de teste e salva o boletim atual como ponto de partida (sem notificar);
3. agenda a tarefa que roda ao entrar no Windows e a cada 30 minutos.

**3. No celular:** no app ntfy, toque em "+" e assine o **tópico** que apareceu no fim do setup (ex.: `suap-a1b2c3d4`). Pronto. Use `test-notification` (abaixo) para confirmar.

Não é preciso deixar nenhum terminal aberto.

### Escolha do tópico (importante)

No ntfy.sh público, **qualquer pessoa que souber o nome do tópico vê suas notificações**. Por isso o setup sugere um nome aleatório difícil de adivinhar — prefira esse. Se quiser privacidade total, dá para rodar seu próprio servidor ntfy e informá-lo no setup (campo "Servidor ntfy").

## Comandos úteis

Rode a partir de `%LOCALAPPDATA%\suap-notifier\venv\Scripts\python.exe`:

| Comando | O que faz |
|---|---|
| `python -m suap_notifier run` | Verifica agora (é o que a tarefa agendada executa) |
| `python -m suap_notifier run --dry-run` | Mostra o boletim lido, sem salvar nem notificar |
| `python -m suap_notifier setup` | Troca matrícula/senha/tópico (ex.: depois de mudar a senha no SUAP) |
| `python -m suap_notifier login` | Abre o Edge para você entrar manualmente, caso o login automático seja barrado pelo reCAPTCHA |
| `python -m suap_notifier test-notification` | Manda uma notificação de teste ao seu celular |

## Privacidade

- A senha e o tópico do ntfy ficam guardados apenas no Gerenciador de Credenciais do Windows.
- O boletim, os cookies de sessão e o log ficam apenas em `%LOCALAPPDATA%\suap-notifier`.
- As notas só saem do seu PC para dois lugares: o próprio SUAP e o servidor ntfy, que entrega o push ao celular. No ntfy.sh público, o texto da notificação passa pelos servidores do ntfy — use um tópico difícil de adivinhar ou um servidor próprio (veja acima).

## Atualizar e desinstalar

```powershell
git pull
powershell -ExecutionPolicy Bypass -File scripts\install.ps1 -SkipSetup   # atualizar
powershell -ExecutionPolicy Bypass -File scripts\install.ps1 -Uninstall   # remover tarefa, senha, tópico e dados
```

## Solução de problemas

- **Nenhuma notificação chega no celular:** rode `test-notification`. Confira se você assinou o **mesmo tópico** no app ntfy e se o servidor é o mesmo do setup. Veja o log em `%LOCALAPPDATA%\suap-notifier\notifier.log`.
- **"Login no SUAP falhou":** a senha salva foi recusada. Rode `setup` novamente.
- **"Não foi possível entrar no SUAP automaticamente":** o reCAPTCHA barrou o login automático. Rode `login` e entre pela janela do Edge.
- **O IFMA só deixa entrar pelo gov.br:** rode `login` e faça o login manual pela janela do Edge; o resto continua automático.

## Variáveis de ambiente (opcional)

- `SUAP_NTFY_TOPIC` e `SUAP_NTFY_SERVER` — sobrescrevem o tópico/servidor salvos no keyring (úteis para testar).
- `SUAP_NOTIFIER_HOME` — muda a pasta de dados.

## Desenvolvimento

```bash
python -m venv .venv
.venv/bin/pip install -e ".[dev]"
.venv/bin/pytest
```

Os testes usam páginas do SUAP anonimizadas em `tests/fixtures/`.

## Estrutura do projeto

```
src/suap_notifier/
  __main__.py   # CLI: run / setup / login / test-notification
  app.py        # orquestra login, verificação e notificação; guarda credenciais
  auth.py       # login no SUAP pelo Edge (Playwright), por causa do reCAPTCHA
  client.py     # sessão HTTP + domínio do SUAP (suap.ifma.edu.br)
  parse.py      # extrai boletim e detalhamento das notas do HTML
  model.py      # Snapshot/Subject/Assessment e o diff entre verificações
  notify.py     # envia o push ao ntfy
  state.py      # persiste sessão e último boletim em disco
scripts/install.ps1   # cria o venv e agenda a tarefa no Windows
tests/                # testes com fixtures anonimizadas
```

## Créditos

Fork de [`rickxz/suap-grade-notifier`](https://github.com/rickxz/suap-grade-notifier) (originalmente para o IFSP, com notificação do Windows). Esta versão aponta para o SUAP do IFMA e entrega as notificações no celular via ntfy.
