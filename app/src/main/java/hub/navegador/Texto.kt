package hub.navegador

// Tradução sem recursos: o código usa o texto em português como chave; fora de pt mostra inglês.
// shortcut: só pt/en; com mais idiomas, migrar para res/values-xx/strings.xml.
private val PT = java.util.Locale.getDefault().language == "pt"
private val EN = mapOf(
    "Início" to "Home", "Navegador" to "Browser", "Favoritos" to "Favorites", "Histórico" to "History",
    "Continuar assistindo" to "Continue watching",
    "Abra um episódio pelo Navegador: o Retoma monta a lista de episódios e guarda aqui onde você parou." to
        "Open an episode in the Browser: Retoma builds the episode list and keeps track of where you stopped.",
    "Nada aqui ainda." to "Nothing here yet.", "Buscar ou digitar endereço" to "Search or type address", "Ir" to "Go",
    "Favoritar" to "Favorite", "Especiais" to "Specials",
    "Link da página copiado: cole no Gemini" to "Page link copied: paste it in Gemini",
    "Não foi possível abrir a página" to "Couldn't open the page",
    "Verifique sua conexão ou se o endereço está certo." to "Check your connection or the address.",
    "Conexão não segura" to "Connection not secure",
    "O certificado deste site é inválido. Por segurança, o Retoma não abriu a página." to "This site's certificate is invalid. For your safety, Retoma didn't open the page.",
    "Tentar de novo" to "Try again", "Este site" to "This site", "Permitir que este site use %s?" to "Allow this site to use %s?",
    "Permitir" to "Allow", "Bloquear" to "Block", "a câmera" to "the camera", "o microfone" to "the microphone",
    "sua localização" to "your location", " e " to " and ",
    "Este download não é suportado" to "This download isn't supported",
    "Permita o acesso e toque no download de novo" to "Allow access and tap the download again",
    "Baixar arquivo?" to "Download file?", "Cancelar" to "Cancel", "Baixar" to "Download",
    "Baixando em Downloads" to "Downloading to Downloads", "Não foi possível baixar" to "Couldn't download",
    "▶ %d episódios" to "▶ %d episodes", " + %d especiais" to " + %d specials",
    "Ler" to "Read", "Não foi possível abrir o PDF" to "Couldn't open the PDF", "Página %d" to "Page %d",
    "Cofre" to "Vault", "Desbloqueie para abrir o cofre" to "Unlock to open the vault", "Mover para o cofre" to "Move to vault",
    "Tirar do cofre" to "Remove from vault", "Configure um bloqueio de tela para usar o cofre" to "Set a screen lock to use the vault",
    "Ferramentas" to "Tools", "Modo leitura" to "Reader mode", "Temporizador de sono" to "Sleep timer", " (%d min)" to " (%d min)",
    "Esta página não tem texto para ler" to "This page has no text to read", "Pausar o vídeo em…" to "Pause video in…", "Desligar" to "Off",
    "Não foi possível abrir o livro" to "Couldn't open the book",
    "Reprodução" to "Playback", "Pausar" to "Pause", "Continuar" to "Resume", "Tocando em segundo plano" to "Playing in background", "Pausado" to "Paused",
    "Salvos" to "Saved", "Salvar página" to "Save page", "Editar" to "Edit", "Salvar" to "Save", "Nome" to "Name", "Geral" to "General",
    "Grupo: %s ▾" to "Group: %s ▾", "Grupo" to "Group", "+ Novo grupo" to "+ New group", "Novo grupo" to "New group", "Ex.: Receitas" to "e.g. Recipes",
    "Criar" to "Create", "Salvo em %s" to "Saved to %s", "Compartilhar" to "Share", "Apagar" to "Delete", "Opções" to "Options",
    "Toque no + no topo de qualquer página para salvá-la aqui." to "Tap + at the top of any page to save it here.",
    "Ultra leve" to "Ultra light", "Buscar ou digitar URL" to "Search or type URL", "Bloqueados" to "Blocked", "Economizados" to "Saved data",
    "Continuar de onde parou" to "Pick up where you left off", "Ver histórico →" to "See history →", "Catálogo do Retoma" to "Retoma catalog",
    "Tudo" to "All", "Vídeos" to "Videos", "Séries" to "Series", "Leitura" to "Reading", "Buscar" to "Search", "Menu" to "Menu",
    "Vídeos sem anúncios, áudio em segundo plano" to "Ad-free videos, background audio", "Qualquer site, sem rastreio" to "Any site, no tracking",
    "Suas séries marcadas" to "Your bookmarked series", "Todos os episódios vistos" to "Every episode watched",
    "Páginas guardadas em grupos" to "Pages saved in groups", "Leitura, timer, PDF e mais" to "Reading, timer, PDF and more",
    "Alertas" to "Alerts", "Novo episódio deve ter saído" to "A new episode should be out", "Avisar novo episódio" to "Alert on new episode",
    "Remover alerta" to "Remove alert", "Alerta removido" to "Alert removed", "Em que dia sai o episódio?" to "Which day does the episode come out?",
    "Alerta: %s às %02d:%02d" to "Alert: %s at %02d:%02d", "Domingo" to "Sunday", "Segunda" to "Monday", "Terça" to "Tuesday",
    "Quarta" to "Wednesday", "Quinta" to "Thursday", "Sexta" to "Friday", "Sábado" to "Saturday",
    "Receita" to "Recipe", "Rende" to "Serves", "Ingredientes" to "Ingredients", "Modo de preparo" to "Method",
    "Sobre e privacidade" to "About & privacy", "Começar" to "Start",
    "Bem-vindo ao Retoma" to "Welcome to Retoma",
    "Nova versão %s" to "New version %s", "Atualizar" to "Update", "Agora não" to "Not now", "Pular esta versão" to "Skip this version",
    "• Toque na casinha para voltar ao início; segure e arraste para o menu rápido.\n• Abra um site de episódios pelo Navegador: o Retoma monta a lista de temporadas para você.\n• Anúncios, rastreadores e pop-ups são bloqueados automaticamente." to
        "• Tap the house to go home; hold and drag for the quick menu.\n• Open an episode site in the Browser: Retoma builds the season list for you.\n• Ads, trackers and pop-ups are blocked automatically.")

fun String.t(): String {
    if (PT) return this
    EN[this]?.let { return it }
    Regex("^Temporada (.+)$").find(this)?.let { return "Season " + it.groupValues[1] }
    Regex("^T(\\S+) · ep (.+)$").find(this)?.let { return "S" + it.groupValues[1] + " · ep " + it.groupValues[2] }
    return this
}
