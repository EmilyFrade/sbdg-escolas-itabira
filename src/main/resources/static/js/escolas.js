const recarregar = montarListagem('/escolas', (escola) => el('tr', {},
  el('td', {}, String(escola.codInep)),
  el('td', {}, escola.nome),
  el('td', {}, escola.municipio),
  el('td', {}, escola.dependencia),
  el('td', {}, escola.situacao),
  el('td', {}, escola.localizacao),
  el('td', {}, new Date(escola.dtAtualizacao).toLocaleDateString('pt-BR')),
  acoes(`escola-form.html?cod=${escola.codInep}`, `/escolas/${escola.codInep}`, escola.nome, () => recarregar()),
));

carregarMunicipios(document.getElementById('codIbge')).catch((e) => avisar(e.mensagem, true));
