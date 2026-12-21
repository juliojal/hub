// Protótipo: detecta a lista de episódios da página só pela estrutura (sem domínios, sem nomes de tema).
// Uso: cole no console da página do episódio, ou inclua via <script>. Resultado em window.__episodios (Promise).
(function () {
  // Texto de link que leva à página com todos os episódios.
  const LINK_SERIE = /todos (?:os )?epis|lista de epis|ver todos|all episodes|episode list/i;
  // Botão curto que só diz "Lista"/"Episódios" (o texto inteiro, para não pegar "Lista de animes").
  const LINK_SERIE_CURTO = /^(?:lista|epis[oó]dios|episodes|todos|all)$/i;
  // Marcador de episódio no texto/URL. Palavras da língua, não de site.
  const MARCADO = /(?:ep(?:is[oó]dio|isode)?|cap(?:[ií]tulo)?)\D{0,3}(\d{1,4}(?:[.,]\d)?)(?!\d)/gi;

  // Número do episódio: "Episódio 5" no texto, depois na URL, depois o último número. Aceita "11.5" (especial/OVA).
  // Especial: "Filme", "OVA 1", "Special" sem "Episódio N" no texto. Fica fora da numeração (senão "OVA 1" vira ep 1).
  const ESPECIAL = /\b(?:ova|oad|ona|filme|movie|especial|special|recap|resumo)s?\b/i;
  function numero(a) {
    const txt = a.textContent || '';
    if (ESPECIAL.test(txt) && ![...txt.matchAll(MARCADO)].length) return { especial: true };
    const href = (a.getAttribute('href') || '').replace(/[?#].*/, '');
    const num = (m) => (m ? parseFloat(m[1].replace(',', '.')) : null);
    const ultimo = (t) => [...t.matchAll(MARCADO)].at(-1); // "/episodio/86-episodio-1": vale o último
    const nUrl = num(ultimo(href.replace(/\/+$/, '').split('/').pop())); // só o último trecho: "/episodio/86-ova-1" não vira 86
    let n = num(ultimo(txt)) ?? nUrl;
    if (n === null) n = num(txt.match(/(\d{1,4}(?:[.,]\d)?)(?!.*\d)/)) ?? num(href.match(/(\d{1,4})(?!.*\d)/));
    const ano = (x) => x !== null && x >= 1900 && x <= 2100; // parece ano, não episódio
    return n === null || ano(n) ? null : { n, alt: nUrl };
  }
  // Texto vale mais (Kimetsu: "Episodio 27" em ".../mugen-ressha-hen-episodio-1"), mas se o texto repete um número
  // e a URL dá um livre, o site errou o título (Fairy Tail: "Episodio 16" em ".../episodio-17").
  function desempatar(eps) {
    const usados = new Set(eps.map((e) => e.n));
    const vistos = new Set();
    for (const e of eps) {
      if (vistos.has(e.n) && e.alt !== null && !usados.has(e.alt)) { e.n = e.alt; usados.add(e.alt); }
      vistos.add(e.n);
    }
    return eps;
  }

  // "/serie-x-episodio-5/" -> "/serie-x-episodio-": episódios da mesma série começam igual (aceita sufixos tipo "-hd").
  const prefixo = (u) => {
    const p = new URL(u).pathname;
    const m = p.match(/^(.*?(?:ep(?:is[oó]dio|isode)?|cap(?:[ií]tulo)?)[-_/.]?)\d/i) || p.match(/^(.*?)\d+\D*$/);
    return m ? m[1] : p;
  };
  // "/x/serie-episodio-" -> "/x/serie": raiz comum a todas as temporadas ("/x/serie-2-episodio-").
  // shortcut: remove um número final como temporada, então "serie-100" vira raiz "serie"; trocar por título da página se der falso positivo.
  const raiz = (pref) => pref.replace(/[-_/.]*(?:ep(?:is[oó]dio|isode)?|cap(?:[ií]tulo)?)?[-_/.]*$/i, '').replace(/[-_]\d+$/, '');

  // Sequência: fração de números consecutivos (1,2,3 = 1.0). "11.5" não conta nem quebra.
  function sequencia(eps) {
    const nums = [...new Set(eps.map((e) => e.n).filter(Number.isInteger))].sort((x, y) => x - y);
    if (nums.length < 2) return 0;
    let seguidos = 0;
    for (let i = 1; i < nums.length; i++) if (nums[i] - nums[i - 1] === 1) seguidos++;
    return seguidos / (nums.length - 1);
  }

  // Título do bloco ("Temporada 2", "Season 3") procurado nos irmãos anteriores, subindo até 3 níveis.
  function rotulo(cont) {
    let p = cont;
    for (let i = 0; i < 3 && p.parentElement; i++) {
      p = p.parentElement;
      for (const c of p.children) {
        if (c.contains(cont)) break;
        const t = c.textContent.trim().replace(/\s+/g, ' ');
        const m = t.length < 80 && t.match(/(?:temporada|season|parte|part)\s*(\d+)/i);
        if (m) return { n: parseInt(m[1], 10), nome: t };
      }
    }
    return null;
  }

  // Validação: só aceita o que parece mesmo uma lista de episódios. Retorna null ou {score, eps, temporadas}.
  function validar(links, base) {
    const origem = new URL(base).origin;
    const aqui = base.split('#')[0];
    // Dedup por URL; entre duplicados (capa + título) fica o link com texto.
    const porUrl = new Map();
    for (const a of links) {
      const h = a.getAttribute('href'); // não a.href: em página baixada ele resolveria contra a URL errada
      if (!h || h.startsWith('#') || /^(?:javascript|mailto):/i.test(h)) continue;
      const u = new URL(h, base);
      if (u.origin !== origem) continue;
      const k = u.href.split('#')[0];
      const prev = porUrl.get(k);
      if (!prev || a.textContent.trim().length > prev.a.textContent.trim().length) porUrl.set(k, { a, url: k });
    }
    if (porUrl.size < 2) return null;
    let eps = [...porUrl.values()].map(({ a, url }) => ({ ...numero(a), url, titulo: a.textContent.trim().replace(/\s+/g, ' '), el: a }))
      .filter((e) => e.n !== undefined || e.especial);
    const especiais = eps.filter((e) => e.especial).map(({ url, titulo }) => ({ url, titulo }));
    eps = eps.filter((e) => !e.especial);
    if (eps.length < 2 || eps.length + especiais.length < porUrl.size * 0.6) return null;

    // Blocos = listas do site. Desempate por bloco: "Episodio 1" repetido entre temporadas é normal, dentro da mesma lista não.
    const blocos = new Map();
    for (const e of eps) {
      const c = e.el.closest('ul, ol, tbody') || e.el.parentElement;
      if (!blocos.has(c)) blocos.set(c, []);
      blocos.get(c).push(e);
    }
    blocos.forEach(desempatar);

    // 1º sinal: o próprio site separa temporadas em blocos (uma lista por temporada).
    const bons = [...blocos].filter(([, g]) => g.length >= 2 && sequencia(g) >= 0.6);
    if (bons.length >= 2) {
      // Sem filtro por URL aqui: temporadas usam slugs diferentes ("-yuukaku-hen", "-stone-wars").
      // shortcut: assume que blocos numerados da mesma estrutura são da mesma série; filtrar se aparecer lista de "relacionados".
      const temporadas = bons.map(([c, g], i) => {
        const rot = rotulo(c);
        return { temporada: rot ? rot.n : i + 1, nome: rot ? rot.nome : 'Temporada ' + (i + 1), atual: g.some((e) => e.url === aqui), eps: g.sort((x, y) => x.n - y.n) };
      });
      const atual = temporadas.find((t) => t.atual) || temporadas[0];
      const total = temporadas.reduce((s, t) => s + t.eps.length, 0);
      return { score: total * 3, eps: atual.eps, temporadas, especiais };
    }

    // 2º sinal (um bloco só): agrupa por prefixo da URL; cada prefixo é uma temporada (ou outra série, descartada).
    const kBase = prefixo(base);
    const grupos = new Map();
    for (const e of eps) {
      const k = prefixo(e.url);
      if (!grupos.has(k)) grupos.set(k, []);
      grupos.get(k).push(e);
    }
    // Grupo principal: o do episódio atual; sem ele, o maior.
    const kMain = grupos.has(kBase) ? kBase : [...grupos.keys()].sort((a, b) => grupos.get(b).length - grupos.get(a).length)[0];
    const main = grupos.get(kMain);
    const seq = sequencia(main);
    if (main.length < 2 || seq < 0.6) return null;
    const r = raiz(kMain);
    const temporadas = [...grupos].filter(([k, g]) => k.startsWith(r) && (k === kMain || (g.length >= 2 && sequencia(g) >= 0.6)))
      .map(([k, g]) => ({ temporada: parseInt((k.slice(r.length).match(/\d+/) || ['1'])[0], 10), atual: k === kBase, eps: g.sort((x, y) => x.n - y.n) }))
      .sort((a, b) => a.temporada - b.temporada);
    const bonusMolde = kMain === kBase ? 3 : 1;
    return { score: new Set(main.map((e) => e.n)).size * seq * bonusMolde, eps: main.sort((x, y) => x.n - y.n), temporadas, especiais };
  }

  // Assinatura estrutural de um link: tags + classes dos 4 ancestros ("ul.lista>li>div.titulo").
  // Classes com dígito (post-123, ativo-5) ficam fora: mudam de página para página.
  function assinatura(a) {
    const partes = [];
    for (let p = a.parentElement, i = 0; p && i < 4; p = p.parentElement, i++) {
      partes.push(p.tagName.toLowerCase() + [...p.classList].filter((c) => !/\d/.test(c)).sort().map((c) => '.' + c).join(''));
    }
    return partes.reverse().join('>');
  }

  // Candidatos descobertos na própria página, nada pré-definido:
  //  - mesma assinatura: junta listas iguais espalhadas (uma por temporada);
  //  - mesmo avô: uma lista isolada.
  function candidatos(doc) {
    const porSig = new Map();
    const porAvo = new Map();
    for (const a of doc.querySelectorAll('a[href]')) {
      const s = assinatura(a);
      if (!porSig.has(s)) porSig.set(s, []);
      porSig.get(s).push(a);
      const g = a.parentElement && a.parentElement.parentElement;
      if (!g) continue;
      if (!porAvo.has(g)) porAvo.set(g, []);
      porAvo.get(g).push(a);
    }
    const lista = [];
    porSig.forEach((links, s) => links.length >= 2 && lista.push({ sig: s, links }));
    porAvo.forEach((links) => links.length >= 2 && lista.push({ sig: assinatura(links[0]), links }));
    return lista;
  }

  // Lista paginada por script: o site embute os episódios como dados ({.."link":"/123","episodio":5..}).
  // Sem nomes de campo: acha objetos com um valor que é URL do site e um campo numérico em sequência,
  // e monta links falsos para passar pela mesma validação.
  function deScripts(doc, base) {
    const origem = new URL(base).origin;
    const grupos = new Map();
    for (const s of doc.querySelectorAll('script:not([src])')) {
      for (const m of s.textContent.matchAll(/\{[^{}]{10,2000}\}/g)) {
        let o;
        try { o = JSON.parse(m[0]); } catch { continue; }
        const k = Object.keys(o).sort().join(',');
        if (!grupos.has(k)) grupos.set(k, []);
        grupos.get(k).push(o);
      }
    }
    const lista = [];
    grupos.forEach((objs, k) => {
      if (objs.length < 2) return;
      const chaves = k.split(',');
      const ehUrl = (v) => typeof v === 'string' && /^(?:https?:)?\//.test(v) && !/\.(?:jpe?g|png|webp|gif|svg|css|js)(?:\?|$)/i.test(v)
        && (() => { try { return new URL(v, base).origin === origem; } catch { return false; } })();
      const kUrl = chaves.find((c) => objs.every((o) => ehUrl(o[c])) && new Set(objs.map((o) => o[c])).size === objs.length);
      if (!kUrl) return;
      // Campo do número: o mais em sequência; empate, o de valores menores (ep 1..n, não id 2364..).
      const ehNum = (v) => /^\d{1,4}(?:\.\d)?$/.test(String(v));
      const nums = chaves.filter((c) => objs.filter((o) => ehNum(o[c])).length >= objs.length * 0.8)
        .map((c) => { const v = objs.filter((o) => ehNum(o[c])).map((o) => +o[c]); return { c, seq: sequencia(v.map((n) => ({ n }))), min: Math.min(...v) }; })
        .sort((x, y) => y.seq - x.seq || x.min - y.min);
      if (!nums.length) return;
      const ul = doc.createElement('ul');
      for (const o of objs) {
        const a = doc.createElement('a');
        a.setAttribute('href', o[kUrl]);
        const v = o[nums[0].c];
        a.textContent = ehNum(v) ? 'Episodio ' + v : String(v); // "Filme", "OVA 1" -> especiais
        ul.appendChild(doc.createElement('li')).appendChild(a);
      }
      lista.push({ sig: 'dados:' + k, links: [...ul.querySelectorAll('a')] });
    });
    return lista;
  }

  function melhorEm(doc, base, sigAprendida) {
    // Atalho: estrutura que já funcionou neste site; se ainda valida, nem testa o resto.
    if (sigAprendida) {
      const links = [...doc.querySelectorAll('a[href]')].filter((a) => assinatura(a) === sigAprendida);
      const r = validar(links, base);
      if (r && r.eps.length >= 5) return { sig: sigAprendida, aprendida: true, ...r };
    }
    let melhor = null;
    for (const c of [...candidatos(doc), ...deScripts(doc, base)]) {
      const r = validar(c.links, base);
      if (!r) continue;
      // Empate (miniatura x título do mesmo episódio): vence o link com texto, que não some quando falta imagem.
      r.score += r.eps.filter((e) => e.titulo).length / r.eps.length;
      if (!melhor || r.score > melhor.score) melhor = { sig: c.sig, ...r };
    }
    return melhor;
  }

  // Memória por site: só a assinatura estrutural que deu certo (nada de links). No app: Room/DataStore.
  const memoriaPadrao = {
    ler: (k) => { try { return JSON.parse(localStorage.getItem('detector:' + k)); } catch { return null; } },
    gravar: (k, v) => { try { localStorage.setItem('detector:' + k, JSON.stringify(v)); } catch { /* modo privado */ } },
  };

  // Título e capa para a galeria: metadados padrão (Open Graph) com o h1 como reserva.
  function info(doc) {
    const meta = (p) => doc.querySelector(`meta[property="${p}"], meta[name="${p}"]`)?.getAttribute('content')?.trim();
    const bruto = meta('og:title') || doc.querySelector('h1')?.textContent || doc.title || '';
    // "Black Clover Episodio 1 Online - Site" -> "Black Clover"
    const titulo = bruto.split(/\s[-|–—]\s/)[0].replace(/\s*(?:ep(?:is[oó]dio|isode)?|cap(?:[ií]tulo)?)\.?\s*\d.*$/i, '').replace(/\s+(?:online|assistir|todos (?:os )?epis)\S*.*$/i, '').replace(/^assistir\s+/i, '').trim();
    return { titulo, capa: meta('og:image') || null };
  }

  const baixarPagina = async (url) => new DOMParser().parseFromString(await fetch(url).then((r) => r.text()), 'text/html');

  // doc permite analisar uma página baixada em segundo plano (sem navegar até ela).
  async function detectar(aqui = location.href, doc0 = document, memoria = memoriaPadrao) {
    const site = new URL(aqui).origin;
    const lembrado = memoria.ler(site) || {};
    let res = melhorEm(doc0, aqui, lembrado.sig);
    let docSerie = null;
    // Página do episódio costuma ter só anterior/próximo: segue para a página da série, se houver.
    const links0 = [...doc0.querySelectorAll('a[href]')];
    const linkSerie = links0.find((a) =>
      LINK_SERIE.test([a.textContent, a.title, a.getAttribute('aria-label'), a.getAttribute('href').replace(/[-_/]+/g, ' ')].join(' ')))
      || links0.find((a) => LINK_SERIE_CURTO.test(a.textContent.trim()));
    // Segue sempre: a lista da página do episódio costuma ser parcial (anterior/próximo, barra lateral).
    if (linkSerie) {
      const url = new URL(linkSerie.getAttribute('href'), aqui).href;
      docSerie = await baixarPagina(url);
      const daSerie = melhorEm(docSerie, aqui, lembrado.sig); // molde comparado com o episódio atual, não com a página da série
      if (daSerie && (!res || daSerie.score > res.score)) res = { ...daSerie, serie: url };
    }
    if (!res) return null;
    res.temAtual = res.eps.some((e) => e.url === aqui.split('#')[0]);
    // Aprende (ou corrige) só se o resultado é confiável: tem o episódio atual.
    if (res.temAtual && res.sig !== lembrado.sig) memoria.gravar(site, { sig: res.sig });
    const iEp = info(doc0);
    const iSerie = docSerie ? info(docSerie) : {};
    res.info = { titulo: iSerie.titulo || iEp.titulo, capa: iSerie.capa || iEp.capa };
    return res;
  }

  // ---- Áudio (dublado / legendado) ----
  const TIPO_AUDIO = [['dublado', /dublad|\bdub\b|dubbed/i], ['legendado', /legendad|\bleg\b|\bsub\b|subbed|legenda/i]];
  const MIDIA = 'iframe[src], video[src], video source[src]';

  // Para onde a aba aponta: href="#id", data-target, aria-controls ou data-* com número da opção.
  function alvoDaAba(a, doc) {
    const ids = [a.getAttribute('href'), a.dataset.target, a.getAttribute('aria-controls') && '#' + a.getAttribute('aria-controls')];
    for (const sel of ids) {
      if (!sel || sel.length < 2 || !sel.startsWith('#')) continue;
      try { const el = doc.querySelector(sel); if (el) return el; } catch { /* id inválido */ }
    }
    return null;
  }

  // Abas cujo texto diz dublado/legendado. Sem ligação explícita, casa a N-ésima aba com o N-ésimo player da página.
  function audios(doc = document) {
    const abas = [...doc.querySelectorAll('a, li, button, span, div')].filter((el) => {
      const t = el.textContent.trim();
      // Aba de verdade não navega: "Dublado" que leva a /genero/dublado é menu, não player.
      const h = el.closest('a')?.getAttribute('href');
      return t.length < 40 && TIPO_AUDIO.some(([, re]) => re.test(t)) && !el.querySelector('a, li, button') && (!h || /^(?:#|javascript:)/i.test(h));
    });
    const players = [...doc.querySelectorAll(MIDIA)];
    const out = [];
    abas.forEach((aba, i) => {
      const alvo = alvoDaAba(aba, doc) || alvoDaAba(aba.closest('a, li, button') || aba, doc);
      const midia = (alvo && alvo.querySelector(MIDIA)) || (abas.length === players.length ? players[i] : null);
      if (!midia) return;
      const tipo = TIPO_AUDIO.find(([, re]) => re.test(aba.textContent))[0];
      out.push({ tipo, rotulo: aba.textContent.trim(), aba, src: midia.getAttribute('src') });
    });
    // Player único, sem abas: o tipo só pode vir do título da página.
    if (!out.length && players.length === 1) out.push({ tipo: /dublad/i.test(doc.title) ? 'dublado' : 'desconhecido', rotulo: '', aba: null, src: players[0].getAttribute('src') });
    return out;
  }

  // Disponibilidade pelo conteúdo do player: tem sinal de vídeo (tag, mime, playlist) = ok; erro HTTP ou aviso
  // de indisponível sem sinal de vídeo = quebrado; nada claro = null (desconhecido, não descarta).
  // No navegador o CORS bloqueia (null); no app a checagem roda no nativo (OkHttp), sem CORS.
  const SINAL_VIDEO = /<video|mime\W{0,12}video|videoplayback|\.m3u8|mpegurl|\.mp4\b|\.webm\b/i;
  const SINAL_ERRO = /unavailable|indispon[ií]vel|n[aã]o est[aá] dispon[ií]vel|not found|n[aã]o encontrad|removed|removid|deleted|exclu[ií]d/i;
  async function verificar(src, baixar = (u) => fetch(u).then((r) => (r.ok ? r.text() : ''))) {
    let html;
    try { html = await baixar(src); } catch { return null; }
    if (!html) return false;
    if (SINAL_VIDEO.test(html)) return true;
    return SINAL_ERRO.test(html) ? false : null;
  }
  // Escolhe o áudio preferido que funciona; se o preferido está quebrado, cai no outro disponível.
  async function escolherAudio(pref = 'dublado', doc = document, baixar) {
    const lista = audios(doc);
    await Promise.all(lista.map(async (x) => { x.ok = await verificar(x.src, baixar); }));
    const nota = (x) => (x.ok === true ? 2 : x.ok === null ? 1 : 0);
    const ordem = [...lista].sort((x, y) => nota(y) - nota(x) || (y.tipo === pref) - (x.tipo === pref));
    return { lista, escolhido: ordem.find((x) => x.ok !== false) || null };
  }

  window.__audios = escolherAudio;
  window.__detectar = detectar; // para testar outra URL de episódio sem navegar
  window.__episodios = detectar().then((res) => {
    if (!res) console.warn('[detector] nenhuma lista de episódios encontrada');
    else {
      console.log('[detector]', res.info.titulo, res.aprendida ? '(estrutura aprendida)' : '', res.serie ? '(da página ' + res.serie + ')' : '', 'episódios:', res.eps.length);
      console.log('[detector] temporadas:', res.temporadas.map((t) => `T${t.temporada}: ${t.eps.length} eps${t.atual ? ' (atual)' : ''}`).join(', '));
      if (res.especiais.length) console.log('[detector] especiais:', res.especiais.map((e) => e.titulo).join(', '));
      console.table(res.eps.map(({ n, titulo, url }) => ({ n, titulo, url })));
    }
    return res;
  });
})();
