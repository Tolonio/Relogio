# Questão pro Claude

App Android que vigia o que chega no **WhatsApp** (fotos e documentos), as **fotos tiradas com a câmera** (qualquer pasta da galeria em `DCIM`), a pasta **Downloads** e, se você quiser, os **prints de tela**. Quando aparece um arquivo novo, o app do Claude abre com o arquivo anexado e o prompt **"resolva"** no campo de texto. Com o "enviar sozinho" ligado, ele também aperta enviar: tudo que chega vai resolvido, sem tocar em nada.

Funciona com a assinatura normal do Claude, sem API paga, a partir do Android 8. Pensado também para relógios Android com 4G e WhatsApp (ex.: Microwear Série 10 Ultra 3): você deixa o celular de lado e resolve questões pontuais pelo relógio.

## Como funciona

- **Enviar sozinho (padrão):** um serviço de acessibilidade aperta "enviar" no Claude por você, então o arquivo chega e já vai resolvido, sem tocar em nada. Ele só age no app do Claude e só nos 60 s depois de o app abrir um arquivo. Ligue em Configurações → Acessibilidade → "Questão pro Claude: enviar sozinho".
- **Abrir sozinho (padrão):** 5 s depois do último arquivo, o Claude abre sozinho com tudo anexado. Precisa da permissão "Mostrar sobre outros apps" (no Xiaomi, também "Exibir janelas pop-up em segundo plano"). Dá para desligar e ficar só com o aviso.
- **Aviso por arquivo:** cada arquivo novo gera (ou atualiza) um aviso com miniatura.
- **Lote:** arquivos que chegam com menos de 3 minutos de intervalo (ex.: 4 fotos de uma prova) vão juntos numa conversa só. O botão **"Só o último"** manda só o mais recente.
- **Prompt configurável:** o padrão é `resolva`. Ele vai junto com o arquivo e também fica copiado: se o Claude não preencher o campo sozinho, é só colar.
- **Bloco no centro de controle** ("Mandar pro Claude") e botão **"Mandar o último arquivo"** no app, para mandar na hora sem esperar aviso.
- Fotos que você mesmo envia (pasta `Sent` do WhatsApp) não geram aviso.
- Religa sozinho depois de reiniciar o celular.

## Instalar

1. Baixe o APK em [Releases → latest](https://github.com/Tolonio/Relogio/releases/tag/latest) (gerado automaticamente pelo GitHub Actions a cada push).
2. **Pelo PC (mais fácil):** coloque `QuestaoProClaude.apk` na mesma pasta do `instalar-no-celular.bat`, ligue o celular no cabo com a depuração USB ativa e rode o `.bat`. Ele instala e já libera acesso aos arquivos, notificações, abrir sobre outros apps e bateria.
3. **Pelo celular:** abra o APK, instale e, no app, toque em cada botão de "Falta liberar".
4. Toque em **Ligar**.

## Limites

- O "enviar sozinho" procura o botão de enviar do Claude pelo nome ("Send"/"Enviar"). Se o Claude mudar a tela numa atualização, pode precisar de ajuste.
- Mensagens de texto do WhatsApp não entram, só arquivos.
- Precisa de "Acesso a todos os arquivos", porque os arquivos do WhatsApp ficam em `Android/media/com.whatsapp`.

## Estrutura

| Arquivo | O que faz |
|---|---|
| `WatchService.kt` | Serviço em primeiro plano; observa o MediaStore (e confere a cada 20 s) |
| `Files.kt` | Pastas vigiadas e busca dos arquivos novos |
| `Batch.kt` | Junta arquivos que chegaram em sequência |
| `Notifs.kt` | Avisos (com miniatura) |
| `SendActivity.kt` / `Claude.kt` | Abre o app do Claude com os anexos e o prompt |
| `SendTileService.kt` | Bloco do centro de controle |
| `MainActivity.kt` | Tela de configuração |
