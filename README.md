# Retoma

Navegador Android ultraleve: sem anúncios, sem rastreio, sem bibliotecas. Kotlin puro com Views nativas, APK minúsculo.
*Ultra-light Android browser: no ads, no tracking, no libraries.* — [English below](#english)

<p align="center">
  <img src="docs/img/demo.gif" width="260" alt="Demonstração">
  <img src="docs/img/inicio.png" width="260" alt="Início">
  <img src="docs/img/radial.png" width="260" alt="Menu radial">
</p>

## O que faz

- **Bloqueio de anúncios e rastreadores**, remoção de `utm_*`/`fbclid` e de banners de cookies.
- **Continuar assistindo**: detecta episódios de séries em qualquer site, monta a lista de episódios e lembra onde você parou (histórico, favoritos, widget na tela inicial).
- **Cofre** com biometria para esconder séries.
- **Salvar páginas** em grupos (uma receita, um artigo) e compartilhar com link que abre no Retoma.
- **Leitor de PDF e EPUB** embutido, **modo leitura**, **timer para dormir**, **áudio em segundo plano**.
- **Menu radial**: segure a casinha e arraste até a opção.
- Pergunta antes de cada site usar câmera, microfone ou localização. Nada é enviado a servidor nosso: não existe servidor.

## Compilar

Requer Android SDK (compileSdk 36) e JDK 17.

```bash
./gradlew assembleDebug
```

Release assinado: crie `keystore.properties` na raiz (fica fora do git) com `storeFile`, `storePassword`, `keyAlias`, `keyPassword` e rode `./gradlew assembleRelease`.

O detector de episódios vive em `prototipo/detector.js` e é copiado para os assets a cada build.

### Link de compartilhamento

`docs/abrir.html` é a página-ponte publicada pelo GitHub Pages (Settings → Pages → pasta `/docs`). Troque `SEU-USUARIO` em `Web.kt` (`LINK_HUB`) pelo seu usuário do GitHub, e `LOJA` em `abrir.html` pelo endereço de download.

## Créditos

Listas de bloqueio baixadas pelo app em tempo de execução (não vêm no código): [hagezi/dns-blocklists](https://github.com/hagezi/dns-blocklists) (GPL-3.0) e [StevenBlack/hosts](https://github.com/StevenBlack/hosts) (MIT).

---

## English

Retoma is a tiny Android browser written in plain Kotlin with native Views and zero dependencies.

- Ad and tracker blocking, tracking-parameter stripping, cookie-banner hiding.
- Episode detector that works on any site: builds the episode list and remembers where you stopped (history, favorites, home-screen widget).
- Biometric vault, saved pages in groups with shareable links, built-in PDF/EPUB reader, reading mode, sleep timer, background audio.
- Radial menu: hold the house button and slide to an option.
- Asks before any site uses camera, microphone or location. No server, no telemetry.

Build with `./gradlew assembleDebug`. See the Portuguese section for release signing and the share-link page.

## Licença

MIT — veja [LICENSE](LICENSE).
