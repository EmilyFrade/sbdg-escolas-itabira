const idImportacao = new URLSearchParams(location.search).get('id');

const CAMADAS = { escola: 'Escolas', trecho: 'Trechos rodoviários' };
const SITUACOES = { valido: 'Válida', corrigido: 'Corrigida', rejeitado: 'Rejeitada' };
const CORES = { valido: '#2f8f46', corrigido: '#d08a12', rejeitado: '#a92b2b' };
const dataHora = (valor) => (valor ? new Date(valor).toLocaleString('pt-BR') : '');
const numero = (valor) => valor.toLocaleString('pt-BR');

// ------------------------------------------------------------ tela inicial

async function iniciarEnvio() {
  document.getElementById('inicio').hidden = false;
  const formulario = document.getElementById('formulario');
  // GeoJSON é WGS 84 pela RFC 7946; o usuário ainda pode trocar o SRID
  formulario.elements.arquivo.addEventListener('change', () => {
    const nome = formulario.elements.arquivo.files[0]?.name.toLowerCase() ?? '';
    if (/\.(geo)?json$/.test(nome)) formulario.elements.srid.value = '4326';
  });
  formulario.addEventListener('submit', async (evento) => {
    evento.preventDefault();
    const resumo = await salvar(formulario, 'POST', '/importacoes', new FormData(formulario));
    if (resumo) {
      irPara(`importacao.html?id=${resumo.idImportacao}`,
        `Arquivo lido: ${resumo.total} linha(s), ${resumo.rejeitadas} rejeitada(s). Confira antes de gravar.`);
    }
  });

  const [historico, fontes] = await Promise.all([api('GET', '/importacoes'), api('GET', '/fontes')]);
  mostrarHistorico(historico);
  mostrarFontes(fontes);
}

function mostrarHistorico(importacoes) {
  const corpo = document.getElementById('historico');
  corpo.replaceChildren(...importacoes.map((i) => el('tr', {},
    el('td', {}, String(i.idImportacao)),
    el('td', {}, dataHora(i.dtEnvio)),
    el('td', {}, CAMADAS[i.camada]),
    el('td', {}, i.arquivo),
    el('td', {}, el('span', { className: `selo ${i.situacao}` }, i.situacao)),
    el('td', { className: 'numero' }, numero(i.total)),
    el('td', { className: 'numero' }, numero(i.validas + i.corrigidas)),
    el('td', { className: 'numero' }, numero(i.rejeitadas)),
    el('td', { className: 'acoes' }, el('a', { className: 'botao', href: `importacao.html?id=${i.idImportacao}` }, 'Abrir')),
  )));
  if (!importacoes.length) {
    corpo.append(el('tr', {}, el('td', { colSpan: 9 }, 'Nenhuma importação feita ainda.')));
  }
}

function mostrarFontes(fontes) {
  const campos = [
    ['Origem', 'orgao'], ['Obtido de', 'obtidoDe'], ['Data', 'dataReferencia'],
    ['Representação', 'representacao'], ['SRID', 'srid'], ['Escala', 'escala'],
    ['Formato', 'formato'], ['Captura', 'metodoCaptura'], ['Tratamentos', 'tratamentos'],
  ];
  document.getElementById('fontes').replaceChildren(...fontes.map((f, i) => el('details', { className: 'fonte', open: i === 0 },
    el('summary', {}, f.titulo),
    el('dl', {}, ...campos.flatMap(([rotulo, chave]) => [
      el('dt', {}, rotulo),
      el('dd', {}, chave === 'srid' ? `EPSG:${f.srid}` : String(f[chave])),
    ])),
  )));
}

// ----------------------------------------------------- relatório de uma carga

let camadaMapa;
let situacaoImportacao;

async function iniciarDetalhe() {
  const detalhe = document.getElementById('detalhe');
  detalhe.hidden = false;
  const importacao = await api('GET', `/importacoes/${idImportacao}`);
  situacaoImportacao = importacao.situacao;
  mostrarResumo(importacao);

  montarListagem(`/importacoes/${idImportacao}/itens`, montarLinha, detalhe);

  const mapa = await criarMapa('mapa');
  const geometrias = await api('GET', `/importacoes/${idImportacao}/geometrias`);
  camadaMapa = L.geoJSON(geometrias, {
    style: (f) => ({ color: CORES[f.properties.situacao], weight: 4 }),
    pointToLayer: (f, posicao) => L.circleMarker(posicao, {
      radius: 6, color: '#fff', weight: 1, fillColor: CORES[f.properties.situacao], fillOpacity: 0.9,
    }),
    onEachFeature: (f, camada) => camada.bindPopup(() => popup(f.properties)),
  }).addTo(mapa);
  // O mapa fica na microrregião (enquadramento de criarMapa); uma linha fora dela
  // aparece ao clicar na tabela.
}

function mostrarResumo(i) {
  document.title = `Importação nº ${i.idImportacao}`;
  document.getElementById('titulo').textContent = `Importação nº ${i.idImportacao}: ${CAMADAS[i.camada]}`;
  const situacao = {
    pendente: 'Ainda não gravada. Confira o relatório e grave as linhas aceitas.',
    efetivada: `Gravada em ${dataHora(i.dtEfetivacao)}.`,
    descartada: 'Descartada. Nada foi gravado.',
  }[i.situacao];
  document.getElementById('descricao').textContent =
    `${i.arquivo} (${i.formato.toUpperCase()}, SRID de origem EPSG:${i.sridOrigem})`
    + `${i.fonte ? `, fonte: ${i.fonte}` : ''}. Enviada em ${dataHora(i.dtEnvio)}. ${situacao}`;

  const cartao = (rotulo, valor, classe = '') => el('div', { className: `cartao ${classe}` },
    el('strong', {}, numero(valor)), el('span', {}, rotulo));
  document.getElementById('resumo').replaceChildren(
    cartao('linhas lidas', i.total),
    cartao('válidas', i.validas, 'valido'),
    cartao('corrigidas', i.corrigidas, 'corrigido'),
    cartao('rejeitadas', i.rejeitadas, 'rejeitado'),
    cartao(i.situacao === 'efetivada' ? 'inseridas' : 'a inserir', i.novas),
    cartao(i.situacao === 'efetivada' ? 'atualizadas' : 'a atualizar', i.existentes),
  );

  const pendente = i.situacao === 'pendente';
  const efetivar = document.getElementById('efetivar');
  const descartar = document.getElementById('descartar');
  efetivar.hidden = !pendente;
  descartar.hidden = !pendente;
  efetivar.disabled = i.novas + i.existentes === 0;
  efetivar.onclick = () => concluir('efetivar', efetivar,
    `${numero(i.novas + i.existentes)} linha(s) gravada(s) em ${CAMADAS[i.camada].toLowerCase()}.`);
  descartar.onclick = () => concluir('descartar', descartar, 'Importação descartada.');
}

async function concluir(acao, botao, mensagem) {
  botao.disabled = true;
  try {
    await api('POST', `/importacoes/${idImportacao}/${acao}`);
    irPara(`importacao.html?id=${idImportacao}`, mensagem);
  } catch (e) {
    avisar(e.mensagem, true);
    botao.disabled = false;
  }
}

function montarLinha(item) {
  const detalhes = [
    ...item.erros.map((texto) => el('li', { className: 'falha' }, texto)),
    ...item.correcoes.map((texto) => el('li', {}, texto)),
  ];
  if (item.acao) {
    const gravada = situacaoImportacao === 'efetivada';
    const texto = item.acao === 'inserir'
      ? (gravada ? 'Inserida.' : 'Será inserida.')
      : (gravada ? `Atualizou o registro ${item.chave}.` : `Atualiza o registro ${item.chave}.`);
    if (situacaoImportacao !== 'descartada') detalhes.push(el('li', {}, texto));
  }
  const linha = el('tr', { className: 'clicavel', title: 'Localizar no mapa' },
    el('td', {}, String(item.linha)),
    el('td', {}, el('span', {}, item.rotulo ?? '(sem nome)'),
      el('span', { className: 'dica bloco' }, [item.chave, item.municipio].filter(Boolean).join(' · '))),
    el('td', {}, el('span', { className: `selo ${item.situacao}` }, SITUACOES[item.situacao])),
    el('td', {}, el('ul', { className: 'detalhes' }, ...detalhes)),
  );
  linha.addEventListener('click', () => localizar(item.linha));
  return linha;
}

function localizar(numeroLinha) {
  const camada = camadaMapa?.getLayers().find((c) => c.feature.properties.linha === numeroLinha);
  if (!camada) {
    avisar('Esta linha não tem geometria aproveitável para mostrar no mapa.', true);
    return;
  }
  const mapa = camada._map;
  if (camada.getLatLng) mapa.setView(camada.getLatLng(), 15);
  else mapa.fitBounds(camada.getBounds(), { padding: [30, 30] });
  camada.openPopup();
  document.getElementById('mapa').scrollIntoView({ block: 'nearest', behavior: 'smooth' });
}

function popup(p) {
  return el('div', {},
    el('strong', {}, `Linha ${p.linha}: ${SITUACOES[p.situacao]}`),
    el('div', {}, p.rotulo ?? ''),
    el('ul', { className: 'detalhes' },
      ...p.erros.map((t) => el('li', { className: 'falha' }, t)),
      ...p.correcoes.map((t) => el('li', {}, t))));
}

(idImportacao ? iniciarDetalhe() : iniciarEnvio())
  .catch((e) => avisar(e.mensagem ?? 'Não foi possível carregar a tela.', true));
