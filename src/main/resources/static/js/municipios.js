async function carregar() {
  const municipios = await api('GET', '/municipios');
  document.querySelector('tbody').replaceChildren(...municipios.map((m) => el('tr', {},
    el('td', {}, String(m.codIbge)),
    el('td', {}, m.nome),
    el('td', {}, m.uf),
    el('td', {}, m.regiaoImediata),
    el('td', { className: 'numero' }, m.areaKm2.toLocaleString('pt-BR', { minimumFractionDigits: 3 })),
    el('td', { className: 'numero' }, m.populacao.toLocaleString('pt-BR')),
  )));
}

carregar().catch((e) => avisar(e.mensagem, true));
