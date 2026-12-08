const recarregar = montarListagem('/trechos', (trecho) => el('tr', {},
  el('td', {}, trecho.codigo ?? 'Sem código'),
  el('td', {}, trecho.localInicial),
  el('td', {}, trecho.localFinal),
  el('td', {}, trecho.municipio),
  el('td', {}, trecho.jurisdicao),
  el('td', {}, trecho.superficie),
  el('td', { className: 'numero' }, trecho.extensaoKm.toLocaleString('pt-BR', { minimumFractionDigits: 3 })),
  acoes(`trecho-form.html?id=${trecho.idTrecho}`, `/trechos/${trecho.idTrecho}`,
    `Trecho ${trecho.codigo ?? 'sem código'} em ${trecho.municipio}, `
      + `${trecho.extensaoKm.toLocaleString('pt-BR')} km`, () => recarregar()),
));

carregarMunicipios(document.getElementById('codIbge')).catch((e) => avisar(e.mensagem, true));
