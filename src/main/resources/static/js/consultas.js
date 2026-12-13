// Consultas espaciais (Integrante 4). Cada aba é um formulário que chama
// /api/consultas/<rota>; a resposta traz o resultado e a referência em GeoJSON,
// as colunas da tabela, um resumo e o SQL executado.

const formularios = [...document.querySelectorAll('form.consulta')];
const abas = [...document.querySelectorAll('.abas [role=tab]')];
const saida = document.getElementById('saida');
const tabela = document.getElementById('resultado');

// Simbologia da referência (o que dá contexto ao resultado)
const ESTILO_REFERENCIA = {
  faixa: { color: '#b7791f', weight: 1, fillColor: '#f2c46d', fillOpacity: 0.3 },
  trecho: { color: '#7a4f05', weight: 3, opacity: 0.85 },
  municipio: { color: '#14624b', weight: 3, fillOpacity: 0.06 },
  uniao: { color: '#6a3d9a', weight: 4, dashArray: '8 6', fillColor: '#6a3d9a', fillOpacity: 0.18 },
};
const NOME_REFERENCIA = {
  faixa: 'Faixa do raio (buffer)', trecho: 'Rodovia', municipio: 'Município', uniao: 'União dos selecionados (ST_Union)',
  ponto: 'Ponto escolhido',
};
const COR_ESCOLA = '#1f5fa8';
const COR_POLIGONO = '#2f8f46';
const CLASSES = ['#edf8e9', '#bae4b3', '#74c476', '#31a354', '#006d2c'];

let mapa;
let grupo;
let camadasResultado = [];
let atual = null; // { formulario, dados, ordem }
let pedido = 0; // só a resposta do último pedido é mostrada

const formatar = (chave, valor) => {
  if (valor === null || valor === undefined) return '';
  if (typeof valor === 'number' && !chave.startsWith('cod_')) return valor.toLocaleString('pt-BR');
  return String(valor);
};

// ------------------------------------------------------------ abas e formulários

function abrir(rota, executarAgora = true) {
  abas.forEach((aba) => {
    const ativa = aba.dataset.alvo === rota;
    aba.setAttribute('aria-selected', ativa);
    aba.tabIndex = ativa ? 0 : -1; // tabindex móvel: Tab entra na aba ativa, as setas trocam
  });
  formularios.forEach((f) => { f.hidden = f.dataset.rota !== rota; });
  history.replaceState(null, '', `#${rota}`);
  const formulario = formularios.find((f) => f.dataset.rota === rota);
  mapa.getContainer().style.cursor = rota === 'proximas' ? 'crosshair' : '';
  if (executarAgora) executar(formulario);
}

async function executar(formulario) {
  const parametros = new URLSearchParams();
  for (const campo of formulario.elements) {
    if (!campo.name || campo.dataset.local !== undefined) continue;
    const valores = campo.multiple ? [...campo.selectedOptions].map((o) => o.value) : [campo.value];
    if (valores.join(',')) parametros.set(campo.name, valores.join(','));
  }
  const botao = formulario.querySelector('[type=submit]');
  const meu = ++pedido;
  botao.disabled = true;
  try {
    const dados = await api('GET', `/consultas/${formulario.dataset.rota}?${parametros}`);
    // Uma troca rápida de aba deixa pedidos antigos em voo; a resposta deles é descartada
    if (meu !== pedido) return;
    mostrarErros(formulario, {});
    atual = { formulario, dados, ordem: null };
    mostrar();
  } catch (e) {
    if (meu !== pedido) return;
    mostrarErros(formulario, e.erros);
    avisar(e.mensagem, true);
  } finally {
    botao.disabled = false;
  }
}

// ------------------------------------------------------------ resultado

function mostrar() {
  const { dados } = atual;
  saida.hidden = false;
  document.getElementById('titulo').textContent = dados.titulo;
  document.getElementById('tecnica').textContent = dados.tecnica;
  document.getElementById('base').textContent = dados.base;
  document.getElementById('resumo').replaceChildren(...Object.entries(dados.resumo).map(([rotulo, valor]) =>
    el('div', { className: 'cartao' }, el('strong', {}, formatar('', valor)), el('span', {}, rotulo))));
  document.getElementById('sql').textContent = dados.sql;
  document.getElementById('parametros').textContent = JSON.stringify(dados.parametros);
  desenharMapa();
  montarTabela();
}

function montarTabela() {
  const { dados, ordem } = atual;
  const cabecalho = tabela.querySelector('thead tr');
  cabecalho.replaceChildren(el('th', { className: 'numero' }, '#'), ...dados.colunas.map((c) => {
    const seta = ordem?.chave === c.chave ? (ordem.sentido > 0 ? ' ▲' : ' ▼') : '';
    const th = el('th', { className: 'ordenavel', tabIndex: 0, title: 'Ordenar' }, c.rotulo + seta);
    const ordenar = () => {
      atual.ordem = { chave: c.chave, sentido: ordem?.chave === c.chave ? -ordem.sentido : 1 };
      montarTabela();
    };
    th.addEventListener('click', ordenar);
    th.addEventListener('keydown', (e) => { if (e.key === 'Enter') ordenar(); });
    return th;
  }));

  const indices = dados.resultado.features.map((_, i) => i);
  if (ordem) {
    const valor = (i) => dados.resultado.features[i].properties[ordem.chave];
    indices.sort((a, b) => {
      const [x, y] = [valor(a), valor(b)];
      return ordem.sentido * (typeof x === 'number' ? x - y : String(x).localeCompare(String(y), 'pt-BR'));
    });
  }
  const corpo = tabela.querySelector('tbody');
  corpo.replaceChildren(...indices.map((i) => {
    const p = dados.resultado.features[i].properties;
    const linha = el('tr', { className: 'clicavel', tabIndex: 0 },
      el('td', { className: 'numero' }, String(i + 1)),
      ...dados.colunas.map((c) => el('td', { className: typeof p[c.chave] === 'number' ? 'numero' : '' },
        formatar(c.chave, p[c.chave]))));
    linha.addEventListener('click', () => localizar(i));
    linha.addEventListener('keydown', (e) => { if (e.key === 'Enter') localizar(i); });
    return linha;
  }));
  if (!indices.length) {
    corpo.append(el('tr', {}, el('td', { colSpan: dados.colunas.length + 1 }, 'Nenhum resultado.')));
  }
}

function conteudoPopup(propriedades, colunas) {
  return el('div', {}, ...colunas.map((c) =>
    el('div', {}, el('strong', {}, `${c.rotulo}: `), formatar(c.chave, propriedades[c.chave]))));
}

// ------------------------------------------------------------ mapa

function desenharMapa() {
  const { dados, formulario } = atual;
  const rota = formulario.dataset.rota;
  grupo.clearLayers();
  camadasResultado = [];

  const referencia = L.geoJSON(dados.referencia, {
    style: (f) => ESTILO_REFERENCIA[f.properties.tipo]
      ?? { radius: 9, color: '#fff', weight: 2, fillColor: '#c0392b', fillOpacity: 1 },
    pointToLayer: (_, latlng) => L.circleMarker(latlng),
    onEachFeature: (f, camada) => {
      // A união não recebe cliques: eles chegam ao município de baixo, que entra ou sai
      // da seleção. Os totais da união ficam nos cartões de resumo.
      if (f.properties.tipo === 'uniao') camada.options.interactive = false;
      else camada.bindTooltip(el('span', {}, f.properties.rotulo), { sticky: true });
    },
  });

  const variavel = formulario.elements.variavel?.value;
  const cor = rota === 'indicadores' ? escalaCores(dados.resultado.features.map((f) => f.properties[variavel])) : null;
  const resultado = L.geoJSON(dados.resultado, {
    // O style do L.geoJSON também vale para os círculos; por isso o teste do tipo
    style: (f) => (f.geometry.type === 'Point'
      ? { radius: 6, color: '#fff', weight: 1.5, fillColor: COR_ESCOLA, fillOpacity: 0.95 }
      : { color: '#1e5631', weight: 1.5, fillColor: COR_POLIGONO, fillOpacity: 0.35 }),
    pointToLayer: (_, latlng) => L.circleMarker(latlng),
    onEachFeature: (f, camada) => {
      camadasResultado.push(camada);
      camada.bindPopup(conteudoPopup(f.properties, dados.colunas));
      if (cor) camada.setStyle({ fillColor: cor(f.properties[variavel]), fillOpacity: 0.75, color: '#41524b', weight: 1 });
      if (rota === 'indicadores') camada.on('click', () => alternarMunicipio(f.properties.cod_ibge));
    },
  });

  // Resultado em polígonos (municípios) fica por baixo da rodovia ou da união
  const poligonos = dados.resultado.features[0]?.geometry.type.endsWith('Polygon');
  if (poligonos) grupo.addLayer(resultado).addLayer(referencia);
  else grupo.addLayer(referencia).addLayer(resultado);

  // Próximas: ligação do ponto a cada escola
  if (rota === 'proximas' && dados.referencia.features.length) {
    const [x, y] = dados.referencia.features[0].geometry.coordinates;
    dados.resultado.features.forEach((f) => {
      const [ex, ey] = f.geometry.coordinates;
      grupo.addLayer(L.polyline([[y, x], [ey, ex]], { color: COR_ESCOLA, weight: 1.5, dashArray: '4 4', interactive: false }));
    });
    resultado.bringToFront();
  }

  const limites = L.featureGroup([referencia, resultado]).getBounds();
  if (rota !== 'indicadores' && limites.isValid()) mapa.fitBounds(limites, { padding: [20, 20], maxZoom: 15, animate: false });
  montarLegenda(rota, dados, cor);
}

// Classes por quantis (5 classes, sequencial em verde)
function escalaCores(valores) {
  const ordenados = valores.filter((v) => v !== null).sort((a, b) => a - b);
  const quebras = [1, 2, 3, 4].map((k) => ordenados[Math.floor((k * ordenados.length) / 5)]);
  const cor = (v) => CLASSES[quebras.filter((q) => v >= q).length];
  cor.quebras = [ordenados[0], ...quebras, ordenados[ordenados.length - 1]];
  return cor;
}

function montarLegenda(rota, dados, cor) {
  const itens = [];
  const tipos = [...new Set(dados.referencia.features.map((f) => f.properties.tipo))];
  if (cor) {
    const q = cor.quebras;
    const opcao = atual.formulario.elements.variavel.selectedOptions[0].textContent;
    itens.push(el('strong', {}, opcao));
    CLASSES.forEach((c, i) => itens.push(el('span', {}, el('i', { className: 'quadrado', style: `background:${c}` }),
      `${formatar('', q[i])} – ${formatar('', q[i + 1])}`)));
  } else if (dados.resultado.features[0]?.geometry.type === 'Point') {
    itens.push(el('span', {}, el('i', { style: `background:${COR_ESCOLA}` }), 'Escola do resultado'));
  } else {
    itens.push(el('span', {}, el('i', { className: 'quadrado', style: `background:${COR_POLIGONO}` }), 'Município do resultado'));
  }
  tipos.forEach((t) => {
    const estilo = ESTILO_REFERENCIA[t];
    const fundo = t === 'ponto' ? '#c0392b' : estilo.fillOpacity ? estilo.fillColor ?? 'transparent' : estilo.color;
    const borda = t === 'ponto' ? '#c0392b' : estilo.color;
    itens.push(el('span', {}, el('i', { className: t === 'trecho' ? 'linha' : t === 'ponto' ? '' : 'quadrado',
      style: `background:${fundo};border:2px solid ${borda}` }), NOME_REFERENCIA[t]));
  });
  document.getElementById('legenda').replaceChildren(...itens);
}

function localizar(indice) {
  const camada = camadasResultado[indice];
  if (!camada) return;
  if (camada.getLatLng) mapa.setView(camada.getLatLng(), Math.max(mapa.getZoom(), 14));
  else mapa.fitBounds(camada.getBounds(), { padding: [20, 20] });
  camada.openPopup();
}

function alternarMunicipio(codigo) {
  const formulario = formularios.find((f) => f.dataset.rota === 'indicadores');
  const opcao = [...formulario.elements.municipios.options].find((o) => Number(o.value) === codigo);
  opcao.selected = !opcao.selected;
  executar(formulario);
}

// ------------------------------------------------------------ início

async function iniciar() {
  mapa = await criarMapa('mapa');
  grupo = L.featureGroup().addTo(mapa);

  const [rodovias, superficies, dependencias, municipios] = await Promise.all([
    api('GET', '/consultas/rodovias'),
    api('GET', '/dominios/superficies'),
    api('GET', '/dominios/dependencias'),
    api('GET', '/municipios'),
  ]);
  document.querySelectorAll('select.rodovias').forEach((s) => s.append(...rodovias.map((r) =>
    el('option', { value: r.codigo }, `${r.codigo} (${formatar('', r.km)} km)`))));
  document.getElementById('superficies').append(...superficies.map((s) => el('option', { value: s.codigo }, s.descricao)));
  document.querySelectorAll('select.dependencias').forEach((s) => s.append(...dependencias.map((d) =>
    el('option', { value: d.codigo }, d.descricao))));
  document.querySelectorAll('select.municipios').forEach((s) => s.append(...municipios.map((m) =>
    el('option', { value: m.codIbge }, m.nome))));
  // Valores iniciais que dão um resultado interessante
  document.querySelector('[data-rota=contencao] [name=municipio]').value = '3131703'; // Itabira
  document.querySelector('[data-rota=intersecao] [name=rodovia]').value = 'BR-381';

  formularios.forEach((f) => f.addEventListener('submit', (e) => { e.preventDefault(); executar(f); }));
  abas.forEach((aba, i) => {
    aba.addEventListener('click', () => abrir(aba.dataset.alvo));
    // Padrão WAI-ARIA de abas: setas, Home e End
    aba.addEventListener('keydown', (e) => {
      const destino = { ArrowRight: i + 1, ArrowLeft: i - 1, Home: 0, End: abas.length - 1 }[e.key];
      if (destino === undefined) return;
      e.preventDefault();
      const proxima = abas[(destino + abas.length) % abas.length];
      proxima.focus();
      abrir(proxima.dataset.alvo);
    });
  });
  const indicadores = formularios.find((f) => f.dataset.rota === 'indicadores');
  indicadores.elements.variavel.addEventListener('change', () => { if (atual?.formulario === indicadores) desenharMapa(); });
  document.getElementById('limpar-selecao').addEventListener('click', () => {
    [...indicadores.elements.municipios.options].forEach((o) => { o.selected = false; });
    executar(indicadores);
  });

  mapa.on('click', (e) => {
    const proximas = formularios.find((f) => f.dataset.rota === 'proximas');
    if (proximas.hidden) return;
    proximas.elements.lon.value = e.latlng.lng.toFixed(6);
    proximas.elements.lat.value = e.latlng.lat.toFixed(6);
    executar(proximas);
  });

  const inicial = location.hash.slice(1);
  abrir(formularios.some((f) => f.dataset.rota === inicial) ? inicial : 'distancia-rodovia');
}

iniciar().catch((e) => avisar(e.mensagem ?? 'Não foi possível carregar a tela.', true));
