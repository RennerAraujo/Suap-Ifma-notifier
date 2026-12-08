# SUAP IFMA Notifier (app Android)

App Android que **avisa no seu celular quando o boletim do SUAP do IFMA muda** — nota nova, mudança de média, de situação ou faltas novas. Tudo roda no próprio aparelho: não precisa de PC ligado nem de servidor, e as notas não passam por nenhum serviço de terceiros (só pelo próprio SUAP).

> Evolução do notificador original (que rodava num PC Windows e mandava push via ntfy). Aqui o celular faz tudo: login, verificação e notificação local. Lógica de leitura/comparação do boletim portada de [`rickxz/suap-grade-notifier`](https://github.com/rickxz/suap-grade-notifier).

## O que é notificado

- Nota nova ou alterada em uma avaliação (A1, A2, Prova… do botão "Detalhar")
- Mudança nas médias (N1, MD, NAF, MFD)
- Mudança de situação (ex.: Cursando → Aprovado)
- Novas faltas

Várias mudanças na mesma verificação viram uma única notificação. Ao tocar nela, abre o boletim no navegador.

## Como funciona

1. **Login:** você entra uma vez numa tela com `WebView` (um navegador de verdade), então o reCAPTCHA do SUAP te trata como usuário normal. O app guarda os cookies da sessão, cifrados no aparelho.
2. **Verificação:** a cada 15 minutos, um `WorkManager` baixa o boletim e as páginas de "Detalhar" por HTTP (usando os cookies) e lê as notas com o Jsoup — sem abrir navegador.
3. **Comparação + aviso:** compara com o último boletim salvo; se mudou, dispara uma notificação local.
4. **Sessão expirada:** quando a sessão do SUAP vence, o app avisa pra você abrir e entrar de novo (o relogin automático exigiria resolver o reCAPTCHA).

## Requisitos

- Android 8.0 (API 26) ou mais recente
- Uma conta de estudante no [SUAP do IFMA](https://suap.ifma.edu.br)

## Como instalar e usar

Como o app não está na Play Store, você instala o APK manualmente (sideload). O APK é **compilado automaticamente pelo GitHub Actions** a cada push — você não precisa do Android Studio.

### 1. Baixar o APK pronto

- Vá em **[Releases](https://github.com/RennerAraujo/Suap-Ifma-notifier/releases)** e baixe o `.apk` da versão mais recente **direto no celular**.
  - (Ou em **Actions → Compilar APK → artifact `SuapIfmaNotifier-APK`**, se preferir pegar o build mais recente antes de virar release.)
- Abra o `.apk` no celular e instale, permitindo **"instalar apps de fontes desconhecidas"** quando o Android pedir.
- Cada versão nova instala por cima da anterior sem apagar seus dados.

> Compilar localmente no Android Studio continua funcionando (abra a pasta, deixe o Gradle Sync rodar e use **Run ▶** ou **Build → Build APK(s)**), mas não é necessário.

### 2. Configurar no celular (primeira vez)

1. Abra o app e **permita notificações**.
2. Digite sua **matrícula** e toque em **Salvar matrícula**.
3. Toque em **Entrar no SUAP** e faça login na tela que abrir (matrícula + senha). A janela fecha sozinha quando a sessão é capturada.
4. Toque em **Liberar bateria (segundo plano)** e isente o app da otimização de bateria — isso evita que o Android mate as verificações em segundo plano.
5. (Opcional) Toque em **Testar notificação** para confirmar que chega.

Pronto. A partir daí o app verifica sozinho a cada 15 minutos.

## Como saber que está funcionando

A tela principal mostra, a qualquer momento:
- **Status:** se está ativo e o resultado da última verificação (ex.: "Sem mudanças (6 disciplinas)" ou "2 mudança(s) detectada(s)") com data e hora.
- **Seu boletim:** as notas e médias que o app realmente leu do SUAP, por disciplina — é a prova de que ele está conseguindo pegar as notas.
- **Mudanças recentes:** o histórico das últimas mudanças detectadas, com horário.

Toque em **Verificar agora** para checar na hora e ver a tela atualizar.

## Botões da tela principal

| Botão | O que faz |
|---|---|
| Salvar matrícula | Guarda sua matrícula (usada na URL do boletim) |
| Entrar no SUAP | Abre o login na WebView e captura a sessão |
| Verificar agora | Dispara uma verificação imediata |
| Testar notificação | Mostra uma notificação de exemplo |
| Liberar bateria (segundo plano) | Abre as configurações pra isentar o app da economia de bateria |

## Observações importantes

- **Intervalo mínimo:** o Android não permite trabalho periódico com menos de 15 minutos. No modo "Doze" (tela apagada por muito tempo, de madrugada) a verificação pode atrasar até o aparelho "acordar" — a mudança não se perde, só chega um pouco depois.
- **Bateria:** fabricantes como Xiaomi, Samsung e Motorola são agressivos em matar apps em segundo plano. Se as notificações pararem, confira a isenção de bateria e a "execução automática/autostart" nas configurações do fabricante.
- **Login só pelo gov.br:** se o IFMA bloquear o login por matrícula/senha, use a mesma tela da WebView para entrar pelo gov.br — o app captura a sessão do mesmo jeito.

## Privacidade

Matrícula, cookies de sessão e o último boletim ficam **cifrados no aparelho** (`EncryptedSharedPreferences`). Os dados só saem do celular para o próprio SUAP. Nenhum servidor intermediário.

## Estrutura do projeto

```
app/src/main/java/com/renneraraujo/suapnotifier/
  model/Boletim.kt       # Subject/Assessment/Snapshot/Change + diff (porte de model.py)
  model/SnapshotJson.kt  # serialização do boletim para guardar no aparelho
  Parser.kt              # extrai boletim e detalhamento do HTML com Jsoup (porte de parse.py)
  SuapClient.kt          # requisições HTTP ao SUAP com os cookies (porte de client.py)
  Storage.kt             # matrícula/cookies/boletim cifrados (EncryptedSharedPreferences)
  Notifications.kt       # canal e notificações locais
  CheckWorker.kt         # verificação periódica em segundo plano (WorkManager)
  Scheduler.kt           # agenda a verificação (15 min) e o "verificar agora"
  LoginActivity.kt       # login na WebView, captura os cookies
  MainActivity.kt        # tela com matrícula, login e status
```

## Créditos

Lógica de leitura e comparação do boletim portada de [`rickxz/suap-grade-notifier`](https://github.com/rickxz/suap-grade-notifier) (originalmente para o IFSP, em Python, com notificação no Windows).
