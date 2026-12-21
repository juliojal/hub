// Self-check do parser de números: node teste-numeros.js
const s = require('fs').readFileSync(__dirname + '/detector.js', 'utf8');
const { numero, desempatar } = new Function(s.slice(s.indexOf('  const MARCADO'), s.indexOf('  // "/serie-x')) + ';return {numero, desempatar}')();
const A = (t, h) => ({ textContent: t, getAttribute: () => h });
let falhas = 0;
const ok = (cond, msg) => { if (!cond) falhas++; console.log(cond ? 'ok   ' : 'FALHA', msg); };
for (const [t, h, e] of [['Episodio 1', '/episodio/86-episodio-1/', 1], ['Episodio 17.5', '/episodio/86-eighty-six-episodio-17-5/', 17.5],
  ['Episodio 11.5', '/episodio/86-eighty-six-ova-1/', 11.5], ['2019', '/ano/2019', null], ['Episodio 7', '/episodio/mob-psycho-100-2-episodio-7/', 7], ['Assistir 03', '/serie-exemplo/3', 3]])
  ok((numero(A(t, h)) || { n: null }).n === e, `${t} ${h} -> ${e}`);
for (const t of ['OVA 1', 'Filme', 'Special 2']) ok((numero(A(t, '/2400')) || {}).especial === true, `${t} -> especial`);
const lista = (pares) => desempatar(pares.map(([t, h]) => numero(A(t, h)))).map((e) => e.n).join(',');
ok(lista([['Episodio 15', '/x-episodio-15/'], ['Episodio 16', '/x-episodio-16/'], ['Episodio 16', '/x-episodio-17/']]) === '15,16,17', 'Fairy Tail: título repetido, vale a URL');
ok(lista([['Episodio 27', '/k-mugen-episodio-1/'], ['Episodio 28', '/k-mugen-episodio-2/']]) === '27,28', 'Kimetsu: numeração contínua do texto vence');
process.exit(falhas ? 1 : 0);
