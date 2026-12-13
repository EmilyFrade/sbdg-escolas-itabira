// Mapa interativo (Integrante 5). Segue o diagrama de apresentação do OMT-G (Base,
// seção 11.2): cada classe (escola, trecho, município) tem mais de uma apresentação,
// escolhida no painel, com as operações de escolha de atributos gráficos,
// classificação por atributo, deslocamento e destaque. A representação no banco não
// muda; só o desenho (seção 5.3). As camadas vêm de /api/mapa/* em GeoJSON e os
// resultados das consultas do Integrante 4, de /api/consultas/*.

// ------------------------------------------------------------ diagrama de apresentação

const APRESENTACOES = {
  escolas: {
    padrao: { titulo: 'Escola', classe: () => 'escola', classes: [{ valor: 'escola', rotulo: 'Escola', cor: '#1f5fa8' }] },
    dependencia: {
      titulo: 'Dependência administrativa',
      classe: (p) => p.cod_dependencia,
      classes: [
        { valor: 1, rotulo: 'Federal', cor: '#6a3d9a' },
        { valor: 2, rotulo: 'Estadual', cor: '#1f78b4' },
        { valor: 3, rotulo: 'Municipal', cor: '#33a02c' },
        { valor: 4, rotulo: 'Privada', cor: '#e6550d' },
      ],
    },
    situacao: {
      titulo: 'Situação de funcionamento',
      classe: (p) => p.cod_situacao,
      classes: [
        { valor: 1, rotulo: 'Em atividade', cor: '#2f8f46' },
        { valor: 2, rotulo: 'Paralisada', cor: '#d08a12' },
        { valor: 3, rotulo: 'Extinta (ano do Censo)', cor: '#a92b2b' },
      ],
    },
    localizacao: {
      titulo: 'Localização',
      classe: (p) => p.localizacao,
      classes: [
        { valor: 'urbana', rotulo: 'Urbana', cor: '#1f5fa8' },
        { valor: 'rural', rotulo: 'Rural', cor: '#b15928' },
      ],
    },
  },
  // Como no exemplo "Trecho por tipo de pavimento" da seção 11.2: a cor e a espessura
  // crescem com a importância da via; tracejado para o que não está pronto ou não tem pavimento.
  trechos: {
    padrao: { titulo: 'Trecho rodoviário', classe: () => 'trecho', classes: [{ valor: 'trecho', rotulo: 'Trecho rodoviário', estilo: { color: '#7a4f05', weight: 2.5 } }] },
    superficie: {
      titulo: 'Tipo de superfície',
      classe: (p) => p.cod_superficie,
      classes: [
        { valor: 'DUP', rotulo: 'Pavimentada duplicada', estilo: { color: '#99000d', weight: 5 } },
        { valor: 'PAV', rotulo: 'Pavimentada', estilo: { color: '#e34a33', weight: 3.5 } },
        { valor: 'EOD', rotulo: 'Em obras de duplicação', estilo: { color: '#e34a33', weight: 3.5, dashArray: '10 6' } },
        { valor: 'EOP', rotulo: 'Em obras de pavimentação', estilo: { color: '#f08c4a', weight: 3, dashArray: '10 6' } },
        { valor: 'IMP', rotulo: 'Implantada (sem pavimento)', estilo: { color: '#8c6d31', weight: 2.5, dashArray: '6 4' } },
        { valor: 'LEN', rotulo: 'Leito natural', estilo: { color: '#a8895a', weight: 2, dashArray: '2 4' } },
        { valor: 'PLA', rotulo: 'Planejada', estilo: { color: '#888888', weight: 2, dashArray: '1 6' } },
        { valor: 'N', rotulo: 'Não informada', estilo: { color: '#555555', weight: 1.5 } },
      ],
    },
    jurisdicao: {
      titulo: 'Jurisdição',
      classe: (p) => p.cod_jurisdicao,
      classes: [
        { valor: 'F', rotulo: 'Federal', estilo: { color: '#b30000', weight: 4 } },
        { valor: 'E', rotulo: 'Estadual', estilo: { color: '#1f78b4', weight: 3 } },
        { valor: 'N', rotulo: 'Não informada', estilo: { color: '#777777', weight: 2 } },
      ],
    },
  },
};
const ESTILO_LIMITE = { color: '#14624b', weight: 1.5, fillColor: '#14624b', fillOpacity: 0.04 };
const COR_RESULTADO = '#d7301f';
// Escala de cinza para o coroplético, como o exemplo "renda em escala de cinza" da seção 11.2:
// não disputa com as cores das escolas, que ficam por cima.
const CLASSES_CINZA = ['#f7f7f7', '#cccccc', '#969696', '#636363', '#252525'];
// Escola do resultado de uma consulta: anel preto em volta do símbolo da escola (destaque)
const ESTILO_RESULTADO_PONTO = { radius: 10, color: '#111', weight: 3, fillOpacity: 0 };
const ZOOM_RECORTE = 12; // a partir deste zoom, os trechos vêm só da área visível

// ------------------------------------------------------------ estado

let mapa;
const camadas = {
  escolas: { dados: null, ocultas: new Set(), grupo: null, marcadores: [], pedido: 0 },
  trechos: { dados: null, ocultas: new Set(), grupo: null, pedido: 0 },
  municipios: { dados: null, ocultas: new Set(), grupo: null },
};
let ligacoes; // linhas do deslocamento até a coordenada real
let consulta = { grupo: null, pedido: 0 };
let selecionado = null; // { tipo, id }

const secao = (nome) => document.querySelector(`[data-camada=${nome}]`);
const apresentacao = (nome) => secao(nome).querySelector('[name=apresentacao]').value;
const visivel = (nome) => secao(nome).querySelector('[name=visivel]').checked;
const ferramenta = () => document.querySelector('[name=ferramenta]:checked').value;
const parametros = (form) => new URLSearchParams([...new FormData(form)].filter(([, v]) => v !== ''));

// ------------------------------------------------------------ legenda

function amostra(tipo, simbolo) {
  if (tipo === 'linha') {
    const { color, weight, dashArray } = simbolo;
    return el('i', { className: 'linha', style: `border-top:${Math.max(weight, 2)}px ${dashArray ? 'dashed' : 'solid'} ${color}` });
  }
  if (tipo === 'anel') return el('i', { style: 'background:transparent;border:3px solid #111;box-shadow:none' });
  if (tipo === 'area') return el('i', { className: 'quadrado', style: `background:${simbolo.fill};border:1px solid ${simbolo.borda}` });
  return el('i', { style: `background:${simbolo}` });
}

// itens: [{ chave, rotulo, quantidade, simbolo }]; clicar esconde ou mostra a classe
function montarLegenda(nome, titulo, tipo, itens) {
  const lista = secao(nome).querySelector('.legenda-mapa');
  const ocultas = camadas[nome].ocultas;
  lista.replaceChildren(el('li', { className: 'titulo' }, titulo), ...itens.map((item) => {
    const ligado = !ocultas.has(String(item.chave));
    const botao = el('button', { type: 'button', title: ligado ? 'Esconder esta classe' : 'Mostrar esta classe' },
      amostra(tipo, item.simbolo), el('span', {}, item.rotulo), el('small', {}, formatar('', item.quantidade)));
    botao.setAttribute('aria-pressed', String(ligado));
    botao.addEventListener('click', () => {
      const chave = String(item.chave);
      if (ocultas.has(chave)) ocultas.delete(chave); else ocultas.add(chave);
      DESENHAR[nome]();
    });
    return el('li', {}, botao);
  }));
}

function contar(features, classe) {
  const contagem = new Map();
  features.forEach((f) => {
    const c = String(classe(f.properties));
    contagem.set(c, (contagem.get(c) ?? 0) + 1);
  });
  return contagem;
}

// ------------------------------------------------------------ escolas (ponto)

async function carregarEscolas() {
  const camada = camadas.escolas;
  const meu = ++camada.pedido;
  const dados = await api('GET', `/mapa/escolas?${parametros(document.getElementById('filtros-escolas'))}`);
  if (meu !== camada.pedido) return;
  camada.dados = dados;
  desenharEscolas();
}

function desenharEscolas() {
  const camada = camadas.escolas;
  if (!camada.dados) return;
  const ap = APRESENTACOES.escolas[apresentacao('escolas')];
  const cores = new Map(ap.classes.map((c) => [String(c.valor), c.cor]));
  camada.grupo.clearLayers();
  camada.marcadores = [];
  camada.dados.features.forEach((f) => {
    const p = f.properties;
    const classe = String(ap.classe(p));
    if (camada.ocultas.has(classe)) return;
    const [x, y] = f.geometry.coordinates;
    const marcador = L.circleMarker([y, x], { pane: 'escolas', radius: 6, color: '#fff', weight: 1.5, fillColor: cores.get(classe) ?? '#777', fillOpacity: 0.95 });
    marcador.feature = f;
    marcador.original = L.latLng(y, x);
    marcador.bindTooltip(el('span', {}, p.nome));
    marcador.on('click', (e) => {
      if (ferramenta() !== 'detalhes') return; // o clique segue para o mapa (raio ou k-NN)
      L.DomEvent.stop(e);
      selecionar('escola', p.cod_inep, marcador);
    });
    camada.grupo.addLayer(marcador);
    camada.marcadores.push(marcador);
  });
  posicionarEscolas();
  reaplicarDestaque('escolas', true);

  const contagem = contar(camada.dados.features, ap.classe);
  montarLegenda('escolas', `${ap.titulo} (${formatar('', camada.dados.features.length)} escolas)`, 'ponto',
    ap.classes.map((c) => ({ chave: c.valor, rotulo: c.rotulo, quantidade: contagem.get(String(c.valor)) ?? 0, simbolo: c.cor })));

  const grupos = camada.dados.features.filter((f) => f.properties.coincidentes > 1);
  const pontos = grupos.filter((f) => f.properties.ordem_no_ponto === 1).length;
  document.getElementById('nota-deslocamento').textContent = grupos.length
    ? `${formatar('', grupos.length)} escolas dividem ${formatar('', pontos)} coordenadas. Com o deslocamento, elas são espalhadas em volta do ponto real só no desenho; a geometria no banco não muda.`
    : 'Nenhuma escola filtrada divide coordenada com outra.';
}

// Deslocamento (seção 11.2): até 8 escolas no mesmo ponto formam um anel; mais que isso,
// uma espiral. A distância é em pixels, então o desenho é refeito a cada zoom.
function deslocamento(indice, total) {
  if (total <= 8) {
    const angulo = (2 * Math.PI * indice) / total - Math.PI / 2;
    return L.point(16 * Math.cos(angulo), 16 * Math.sin(angulo));
  }
  const angulo = indice * 2.39996; // ângulo de ouro: espalha sem sobrepor
  const raio = 9 + 6 * Math.sqrt(indice + 1);
  return L.point(raio * Math.cos(angulo), raio * Math.sin(angulo));
}

function posicionarEscolas() {
  const deslocar = secao('escolas').querySelector('[name=deslocar]').checked;
  ligacoes.clearLayers();
  camadas.escolas.marcadores.forEach((m) => {
    const p = m.feature.properties;
    if (!deslocar || p.coincidentes < 2) {
      m.setLatLng(m.original);
      return;
    }
    const ponto = mapa.latLngToLayerPoint(m.original).add(deslocamento(p.ordem_no_ponto - 1, p.coincidentes));
    m.setLatLng(mapa.layerPointToLatLng(ponto));
    ligacoes.addLayer(L.polyline([m.original, m.getLatLng()], { pane: 'escolas', color: '#333', weight: 1, opacity: 0.6, interactive: false }));
    if (p.ordem_no_ponto === 1) {
      ligacoes.addLayer(L.circleMarker(m.original, { pane: 'escolas', radius: 2.5, color: '#333', fillColor: '#333', fillOpacity: 1, interactive: false }));
    }
  });
  camadas.escolas.marcadores.forEach((m) => m.bringToFront());
}

// ------------------------------------------------------------ trechos (linha)

async function carregarTrechos() {
  const camada = camadas.trechos;
  if (!visivel('trechos')) return;
  const busca = parametros(document.getElementById('filtros-trechos'));
  const zoom = mapa.getZoom();
  busca.set('zoom', zoom);
  // Nos zooms próximos, só a área visível (com folga), filtrada com && pelo índice GiST
  if (zoom >= ZOOM_RECORTE) busca.set('area', mapa.getBounds().pad(0.3).toBBoxString());
  // Até o zoom 11 o pedido não depende da área: arrastar o mapa não muda nada
  if (camada.dados && busca.toString() === camada.ultimaBusca) return;
  const meu = ++camada.pedido;
  const dados = await api('GET', `/mapa/trechos?${busca}`);
  if (meu !== camada.pedido) return;
  camada.dados = dados;
  camada.ultimaBusca = busca.toString();
  camada.recorte = busca.has('area');
  desenharTrechos();
}

function estiloTrecho(f) {
  const ap = APRESENTACOES.trechos[apresentacao('trechos')];
  const classe = ap.classes.find((c) => String(c.valor) === String(ap.classe(f.properties)));
  return { ...(classe?.estilo ?? { color: '#555', weight: 2 }), opacity: 0.9, lineCap: 'butt' };
}

function desenharTrechos() {
  const camada = camadas.trechos;
  if (!camada.dados) return;
  const ap = APRESENTACOES.trechos[apresentacao('trechos')];
  camada.grupo.clearLayers();
  camada.grupo.addLayer(L.geoJSON(camada.dados, {
    pane: 'trechos',
    filter: (f) => !camada.ocultas.has(String(ap.classe(f.properties))),
    style: estiloTrecho,
    onEachFeature: (f, linha) => {
      linha.bindTooltip(el('span', {}, `${f.properties.codigo} · ${f.properties.superficie}`), { sticky: true });
      linha.on('click', (e) => {
        if (ferramenta() !== 'detalhes') return;
        L.DomEvent.stop(e);
        selecionar('trecho', f.properties.id_trecho, linha);
      });
    },
  }));
  // Com o recorte, um trecho some só porque saiu da área visível; aí o painel fica
  reaplicarDestaque('trechos', !camada.recorte);

  const contagem = contar(camada.dados.features, ap.classe);
  montarLegenda('trechos', `${ap.titulo} (${formatar('', camada.dados.features.length)} trechos${camada.recorte ? ' na área visível' : ''})`, 'linha',
    ap.classes.filter((c) => contagem.has(String(c.valor)) || camada.ocultas.has(String(c.valor)))
      .map((c) => ({ chave: c.valor, rotulo: c.rotulo, quantidade: contagem.get(String(c.valor)) ?? 0, simbolo: c.estilo })));

  const g = camada.dados.generalizacao;
  document.getElementById('nota-generalizacao').textContent = g.tolerancia_m
    ? `Generalização cartográfica no zoom ${g.zoom}: simplificação com tolerância de ${formatar('', g.tolerancia_m)} m em UTM 23S, de ${formatar('', g.vertices_originais)} para ${formatar('', g.vertices_exibidos)} vértices.`
    : `Zoom ${g.zoom}: geometria completa, com ${formatar('', g.vertices_exibidos)} vértices.`;
}

// ------------------------------------------------------------ municípios (subdivisão planar)

async function carregarMunicipios() {
  camadas.municipios.dados = await api('GET', '/mapa/municipios');
  desenharMunicipios();
}

function desenharMunicipios() {
  const camada = camadas.municipios;
  if (!camada.dados) return;
  const variavel = apresentacao('municipios');
  const select = secao('municipios').querySelector('[name=apresentacao]');
  const cor = variavel === 'padrao' ? null : escalaCores(camada.dados.features.map((f) => f.properties[variavel]), CLASSES_CINZA);
  const faixa = (v) => cor.classes.indexOf(cor(v));

  camada.grupo.clearLayers();
  camada.grupo.addLayer(L.geoJSON(camada.dados, {
    pane: 'municipios',
    style: (f) => {
      if (!cor) return ESTILO_LIMITE;
      const oculta = camada.ocultas.has(String(faixa(f.properties[variavel])));
      return { color: '#41524b', weight: 1, fillColor: cor(f.properties[variavel]), fillOpacity: oculta ? 0 : 0.55 };
    },
    onEachFeature: (f, poligono) => {
      poligono.bindTooltip(el('span', {}, cor
        ? `${f.properties.municipio}: ${formatar('', f.properties[variavel])}`
        : f.properties.municipio), { sticky: true });
      poligono.on('click', (e) => {
        if (ferramenta() !== 'detalhes') return;
        L.DomEvent.stop(e);
        selecionar('municipio', f.properties.cod_ibge, poligono);
      });
    },
  }));
  reaplicarDestaque('municipios', true);

  if (!cor) {
    montarLegenda('municipios', `Limite municipal (${camada.dados.features.length} municípios)`, 'area',
      [{ chave: 'limite', rotulo: 'Município', quantidade: camada.dados.features.length, simbolo: { fill: 'rgb(20 98 75 / .08)', borda: ESTILO_LIMITE.color } }]);
    return;
  }
  // Classificação por quantis: 5 faixas, como "Classificar(atributo)" na seção 11.2
  const q = cor.quebras;
  const contagem = contar(camada.dados.features, (p) => faixa(p[variavel]));
  montarLegenda('municipios', `${select.selectedOptions[0].textContent} (quantis)`, 'area',
    cor.classes.map((c, i) => ({ chave: i, rotulo: `${formatar('', q[i])} a ${formatar('', q[i + 1])}`, quantidade: contagem.get(String(i)) ?? 0, simbolo: { fill: c, borda: '#41524b' } })));
}

const DESENHAR = { escolas: desenharEscolas, trechos: desenharTrechos, municipios: desenharMunicipios };
const TIPO_DA_CAMADA = { escola: 'escolas', trecho: 'trechos', municipio: 'municipios' };

// ------------------------------------------------------------ seleção, destaque e detalhes

function encontrar(tipo, id) {
  if (tipo === 'escola') return camadas.escolas.marcadores.find((m) => m.feature.properties.cod_inep === id);
  const nome = tipo === 'trecho' ? 'trechos' : 'municipios';
  const chave = tipo === 'trecho' ? 'id_trecho' : 'cod_ibge';
  let achada = null;
  camadas[nome].grupo.eachLayer((g) => g.eachLayer?.((l) => { if (l.feature.properties[chave] === id) achada = l; }));
  return achada;
}

// Destaque e exagero (seção 11.2): o selecionado cresce, ganha contorno e vem para a frente
function destacar(tipo, camada, ligar) {
  if (tipo === 'escola') {
    camada.setRadius(ligar ? 10 : 6);
    camada.setStyle(ligar ? { color: '#111', weight: 3 } : { color: '#fff', weight: 1.5 });
  } else if (tipo === 'trecho') {
    const base = estiloTrecho(camada.feature);
    camada.setStyle(ligar ? { ...base, weight: base.weight + 4, opacity: 1 } : base);
  } else {
    camada.setStyle(ligar ? { color: '#e0a526', weight: 4 } : { color: apresentacao('municipios') === 'padrao' ? ESTILO_LIMITE.color : '#41524b', weight: apresentacao('municipios') === 'padrao' ? ESTILO_LIMITE.weight : 1 });
  }
  if (ligar) camada.bringToFront();
}

function selecionar(tipo, id, camada) {
  if (selecionado) {
    const anterior = encontrar(selecionado.tipo, selecionado.id);
    if (anterior) destacar(selecionado.tipo, anterior, false);
  }
  selecionado = { tipo, id };
  destacar(tipo, camada, true);
  mostrarDetalhes(tipo, camada.feature.properties, camada);
}

// Depois de redesenhar uma camada: destaca de novo o selecionado ou, se um filtro ou a
// legenda o tirou do mapa, fecha o painel de detalhes
function reaplicarDestaque(nome, fecharSeSumiu) {
  if (!selecionado || TIPO_DA_CAMADA[selecionado.tipo] !== nome) return;
  const camada = encontrar(selecionado.tipo, selecionado.id);
  if (camada) destacar(selecionado.tipo, camada, true);
  else if (fecharSeSumiu) limparSelecao();
}

function limparSelecao() {
  selecionado = null;
  document.getElementById('painel-detalhes').hidden = true;
}

function botao(texto, acao) {
  return el('button', { type: 'button', onclick: acao }, texto);
}

function mostrarDetalhes(tipo, p, camada) {
  const painel = document.getElementById('painel-detalhes');
  const atributos = [];
  const acoes = [];
  const nota = document.getElementById('detalhes-nota');
  nota.hidden = true;
  let titulo;
  let rotuloTipo;

  if (tipo === 'escola') {
    const [x, y] = camada.feature.geometry.coordinates;
    titulo = p.nome;
    rotuloTipo = 'Escola (ponto)';
    atributos.push(['Código INEP', p.cod_inep], ['Município', p.municipio], ['Dependência', p.dependencia],
      ['Situação', p.situacao], ['Localização', p.localizacao], ['Endereço', p.endereco], ['Bairro', p.bairro],
      ['CEP', p.cep], ['Coordenada (SIRGAS 2000)', `${y.toFixed(6)}, ${x.toFixed(6)}`]);
    if (p.coincidentes > 1) {
      nota.hidden = false;
      nota.textContent = `Outras ${p.coincidentes - 1} escolas têm exatamente esta coordenada. No mapa, a posição foi deslocada só para visualização (deslocamento, Base, seção 11.2).`;
    }
    const raio = document.querySelector('[name=raio]').value || '3';
    acoes.push(
      botao('Rodovia pavimentada mais próxima', () => rodoviaMaisProxima(p)),
      botao(`Escolas num raio de ${raio} km`, () => executarConsulta('raio', { lon: x, lat: y, raio })),
      botao('Ela e as 5 escolas mais próximas', () => executarConsulta('proximas', { lon: x, lat: y, quantidade: 6 })),
      el('a', { className: 'botao', href: `escola-form.html?cod=${p.cod_inep}` }, 'Editar escola'));
  } else if (tipo === 'trecho') {
    titulo = p.codigo === 'sem código' ? `Trecho ${p.id_trecho}` : `${p.codigo} · trecho ${p.id_trecho}`;
    rotuloTipo = 'Trecho rodoviário (linha)';
    atributos.push(['Rodovia', p.codigo], ['Superfície', p.superficie], ['Jurisdição', p.jurisdicao],
      ['Extensão (km, UTM 23S)', p.extensao_km], ['Município', p.municipio], ['Vértices no banco', p.vertices]);
    if (p.codigo !== 'sem código') {
      acoes.push(botao('Municípios que esta rodovia atravessa', () => executarConsulta('intersecao', { rodovia: p.codigo, predicado: 'intersects' })),
        botao(`Escolas a até 1 km da ${p.codigo}`, () => executarConsulta('distancia-rodovia', { rodovia: p.codigo, raio: 1 })));
    }
    acoes.push(el('a', { className: 'botao', href: `trecho-form.html?id=${p.id_trecho}` }, 'Editar trecho'));
  } else {
    titulo = p.municipio;
    rotuloTipo = 'Município (subdivisão planar): contagem por região';
    atributos.push(['Código IBGE', p.cod_ibge], ['População', p.populacao], ['Área (km²)', p.area_km2],
      ['Escolas', p.escolas], ['Em atividade', p.em_atividade], ['Rurais', p.rurais], ['Federais', p.federais],
      ['Estaduais', p.estaduais], ['Municipais', p.municipais], ['Privadas', p.privadas],
      ['Escolas por 100 km²', p.escolas_100km2], ['Escolas por 10 mil hab.', p.escolas_10mil_hab],
      ['Km de rodovia', p.km_rodovia], ['Km pavimentados', p.km_pavimentada]);
    acoes.push(
      botao('Escolas contidas (ST_CoveredBy)', () => executarConsulta('contencao', { municipio: p.cod_ibge, predicado: 'coveredby' })),
      botao('Filtrar as escolas deste município', () => {
        document.querySelector('#filtros-escolas [name=municipio]').value = p.cod_ibge;
        secao('escolas').querySelector('details').open = true;
        carregarEscolas().catch(falha);
      }));
  }

  document.getElementById('detalhes-titulo').textContent = titulo;
  document.getElementById('detalhes-tipo').textContent = rotuloTipo;
  document.getElementById('detalhes-atributos').replaceChildren(...atributos
    .filter(([, v]) => v !== null && v !== undefined && v !== '')
    .flatMap(([rotulo, valor]) => [el('dt', {}, rotulo), el('dd', {}, formatar(rotulo.startsWith('Código') ? 'cod_' : '', valor))]));
  document.getElementById('detalhes-acoes').replaceChildren(...acoes);
  painel.hidden = false;
  painel.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
}

// ------------------------------------------------------------ resultados das consultas no mapa

async function executarConsulta(rota, params) {
  const busca = new URLSearchParams(Object.entries(params).filter(([, v]) => v !== '' && v !== null && v !== undefined));
  const meu = ++consulta.pedido;
  try {
    const dados = await api('GET', `/consultas/${rota}?${busca}`);
    if (meu !== consulta.pedido) return;
    desenharConsulta(dados, rota);
    history.replaceState(null, '', `#consulta=${rota}&${busca}`);
  } catch (e) {
    if (meu === consulta.pedido) falha(e);
  }
}

async function rodoviaMaisProxima(p) {
  const meu = ++consulta.pedido;
  try {
    const referencia = await api('GET', `/mapa/escolas/${p.cod_inep}/rodovia`);
    if (meu !== consulta.pedido) return;
    const ligacao = referencia.features.find((f) => f.properties.tipo === 'ligacao')?.properties;
    referencia.features.forEach((f) => { f.properties.rotulo = `${f.properties.rodovia}: ${formatar('', f.properties.distancia_m)} m`; });
    desenharConsulta({
      titulo: 'Rodovia pavimentada mais próxima',
      tecnica: `${p.nome}. Vizinho mais próximo (k-NN com <->) e menor ligação com ST_ShortestLine; distância em GEOGRAPHY.`,
      resumo: ligacao ? { Rodovia: ligacao.rodovia, Superfície: ligacao.superficie, 'Distância (m)': ligacao.distancia_m } : { Resultado: 'nenhuma' },
      colunas: [],
      resultado: { type: 'FeatureCollection', features: [] },
      referencia,
    }, null);
  } catch (e) {
    if (meu === consulta.pedido) falha(e);
  }
}

function desenharConsulta(dados, rota) {
  consulta.grupo.clearLayers();
  const referencia = L.geoJSON(dados.referencia, {
    pane: 'consultaReferencia',
    style: (f) => ESTILO_REFERENCIA[f.properties.tipo] ?? { radius: 8, color: '#fff', weight: 2, fillColor: '#111', fillOpacity: 1 },
    // O pointToLayer não herda o pane do L.geoJSON: sem isto, o ponto vai para o painel padrão, embaixo das
    // escolas. O ponto escolhido fica por cima, junto com o resultado.
    pointToLayer: (_, latlng) => L.circleMarker(latlng, { pane: 'consulta' }),
    onEachFeature: (f, camada) => {
      if (f.properties.tipo === 'uniao') camada.options.interactive = false;
      else camada.bindTooltip(el('span', {}, f.properties.rotulo ?? ''), { sticky: true });
    },
  });
  const variavel = 'escolas_100km2';
  const cor = rota === 'indicadores' ? escalaCores(dados.resultado.features.map((f) => f.properties[variavel]), CLASSES_CINZA) : null;
  const resultado = L.geoJSON(dados.resultado, {
    pane: 'consulta',
    style: (f) => {
      if (f.geometry.type === 'Point') return ESTILO_RESULTADO_PONTO;
      if (cor) return { color: '#41524b', weight: 1, fillColor: cor(f.properties[variavel]), fillOpacity: 0.6 };
      return { color: COR_RESULTADO, weight: 2.5, fillColor: COR_RESULTADO, fillOpacity: 0.25 };
    },
    pointToLayer: (_, latlng) => L.circleMarker(latlng, { pane: 'consulta' }),
    onEachFeature: (f, camada) => {
      camada.bindPopup(conteudoPopup(f.properties, dados.colunas));
      // Escola do resultado: o clique abre o popup e não dispara a ferramenta de raio ou k-NN
      if (f.geometry.type === 'Point') camada.on('click', (e) => L.DomEvent.stop(e));
    },
  });
  const poligonos = dados.resultado.features[0]?.geometry.type.endsWith('Polygon');
  if (poligonos) consulta.grupo.addLayer(resultado).addLayer(referencia);
  else consulta.grupo.addLayer(referencia).addLayer(resultado);

  if (rota === 'proximas' && dados.referencia.features.length) {
    const [x, y] = dados.referencia.features[0].geometry.coordinates;
    dados.resultado.features.forEach((f) => {
      const [ex, ey] = f.geometry.coordinates;
      consulta.grupo.addLayer(L.polyline([[y, x], [ey, ex]], { pane: 'consultaReferencia', color: COR_RESULTADO, weight: 1.5, dashArray: '4 4', interactive: false }));
    });
  }
  const limites = consulta.grupo.getBounds();
  if (limites.isValid()) mapa.fitBounds(limites, { padding: [30, 30], maxZoom: 15, animate: false });

  // Painel do resultado
  document.getElementById('consulta-titulo').textContent = dados.titulo;
  document.getElementById('consulta-tecnica').textContent = dados.base ? `${dados.tecnica}. Base: ${dados.base}.` : dados.tecnica;
  document.getElementById('consulta-resumo').replaceChildren(...Object.entries(dados.resumo).map(([rotulo, valor]) =>
    el('div', { className: 'cartao' }, el('strong', {}, formatar('', valor)), el('span', {}, rotulo))));
  const itens = [];
  if (cor) {
    cor.classes.forEach((c, i) => itens.push(el('li', {}, amostra('area', { fill: c, borda: '#41524b' }),
      `${formatar('', cor.quebras[i])} a ${formatar('', cor.quebras[i + 1])} escolas / 100 km²`)));
  } else if (dados.resultado.features.length) {
    itens.push(el('li', {}, poligonos ? amostra('area', { fill: 'rgb(215 48 31 / .25)', borda: COR_RESULTADO }) : amostra('anel'),
      `${poligonos ? 'Município' : 'Escola'} do resultado (${dados.resultado.features.length})`));
  }
  [...new Set(dados.referencia.features.map((f) => f.properties.tipo))].forEach((t) => {
    const estilo = ESTILO_REFERENCIA[t];
    if (!estilo) itens.push(el('li', {}, amostra('ponto', '#111'), NOME_REFERENCIA[t] ?? t));
    else if (t === 'trecho' || t === 'ligacao') itens.push(el('li', {}, amostra('linha', estilo), NOME_REFERENCIA[t]));
    else itens.push(el('li', {}, amostra('area', { fill: estilo.fillOpacity ? estilo.fillColor : 'transparent', borda: estilo.color }), NOME_REFERENCIA[t]));
  });
  document.getElementById('consulta-legenda').replaceChildren(...itens);
  // O raio e a rodovia mais próxima só existem no mapa; as outras têm aba na tela de consultas
  const temAba = rota && rota !== 'raio';
  document.getElementById('consulta-abrir').hidden = !temAba;
  document.getElementById('consulta-abrir').href = temAba ? `consultas.html#${rota}` : 'consultas.html';
  const painel = document.getElementById('painel-consulta');
  painel.hidden = false;
  painel.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
}

function removerConsulta() {
  consulta.pedido++;
  consulta.grupo.clearLayers();
  document.getElementById('painel-consulta').hidden = true;
  history.replaceState(null, '', location.pathname);
}

// ------------------------------------------------------------ início

function falha(e) {
  avisar(e.mensagem ?? 'Não foi possível carregar o mapa.', true);
}

function preencher(seletor, itens, valor, texto) {
  document.querySelectorAll(seletor).forEach((s) => s.append(...itens.map((i) => el('option', { value: valor(i) }, texto(i)))));
}

async function iniciar() {
  mapa = await criarMapa('mapa', { limites: false });
  // Ordem de desenho: polígonos embaixo, depois linhas, pontos e, por cima, o resultado da consulta
  [['municipios', 410], ['trechos', 420], ['consultaReferencia', 430], ['escolas', 440], ['consulta', 450]]
    .forEach(([nome, z]) => { mapa.createPane(nome).style.zIndex = z; });
  Object.values(camadas).forEach((c) => { c.grupo = L.featureGroup().addTo(mapa); });
  ligacoes = L.layerGroup().addTo(mapa);
  consulta.grupo = L.featureGroup().addTo(mapa);
  L.control.scale({ imperial: false }).addTo(mapa);

  const [municipios, dependencias, situacoes, superficies, jurisdicoes, rodovias] = await Promise.all([
    api('GET', '/municipios'), api('GET', '/dominios/dependencias'), api('GET', '/dominios/situacoes'),
    api('GET', '/dominios/superficies'), api('GET', '/dominios/jurisdicoes'), api('GET', '/consultas/rodovias')]);
  preencher('select.municipios', municipios, (m) => m.codIbge, (m) => m.nome);
  preencher('select.dependencias', dependencias, (d) => d.codigo, (d) => d.descricao);
  preencher('select.situacoes', situacoes, (d) => d.codigo, (d) => d.descricao);
  preencher('select.superficies', superficies, (d) => d.codigo, (d) => d.descricao);
  preencher('select.jurisdicoes', jurisdicoes, (d) => d.codigo, (d) => d.descricao);
  preencher('select.rodovias', rodovias, (r) => r.codigo, (r) => `${r.codigo} (${formatar('', r.km)} km)`);

  await Promise.all([carregarMunicipios(), carregarEscolas(), carregarTrechos()]);

  // Painel: visibilidade, apresentação, filtros
  ['escolas', 'trechos', 'municipios'].forEach((nome) => {
    const s = secao(nome);
    s.querySelector('[name=visivel]').addEventListener('change', (e) => {
      const ligado = e.target.checked;
      s.classList.toggle('desligada', !ligado);
      if (ligado) mapa.addLayer(camadas[nome].grupo); else mapa.removeLayer(camadas[nome].grupo);
      if (nome === 'escolas') { if (ligado) mapa.addLayer(ligacoes); else mapa.removeLayer(ligacoes); }
      if (nome === 'trechos' && ligado) carregarTrechos().catch(falha);
    });
    s.querySelector('[name=apresentacao]').addEventListener('change', () => {
      camadas[nome].ocultas.clear();
      DESENHAR[nome]();
    });
  });
  secao('escolas').querySelector('[name=deslocar]').addEventListener('change', posicionarEscolas);

  const aoDigitar = (form, carregar) => {
    let espera;
    form.addEventListener('input', () => {
      clearTimeout(espera);
      espera = setTimeout(() => carregar().catch(falha), 300);
    });
    form.addEventListener('submit', (e) => e.preventDefault());
  };
  aoDigitar(document.getElementById('filtros-escolas'), carregarEscolas);
  aoDigitar(document.getElementById('filtros-trechos'), carregarTrechos);

  // Zoom: refaz o deslocamento (em pixels) e pede os trechos com a generalização do novo zoom
  let espera;
  mapa.on('zoomend', posicionarEscolas);
  mapa.on('moveend', () => {
    clearTimeout(espera);
    espera = setTimeout(() => carregarTrechos().catch(falha), 250);
  });

  // Ferramentas de clique: raio (ST_DWithin + buffer) e vizinhos mais próximos (k-NN)
  document.querySelectorAll('[name=ferramenta]').forEach((r) => r.addEventListener('change', () => {
    mapa.getContainer().classList.toggle('mirando', ferramenta() !== 'detalhes');
  }));
  mapa.on('click', (e) => {
    const lon = e.latlng.lng.toFixed(6);
    const lat = e.latlng.lat.toFixed(6);
    if (ferramenta() === 'raio') executarConsulta('raio', { lon, lat, raio: document.querySelector('[name=raio]').value });
    else if (ferramenta() === 'proximas') executarConsulta('proximas', { lon, lat, quantidade: document.querySelector('[name=quantidade]').value });
  });
  document.getElementById('consulta-remover').addEventListener('click', removerConsulta);

  // Resultado vindo da tela de consultas: mapa.html#consulta=<rota>&<parâmetros>
  const pedidoInicial = new URLSearchParams(location.hash.slice(1));
  const rota = pedidoInicial.get('consulta');
  if (rota) {
    pedidoInicial.delete('consulta');
    executarConsulta(rota, Object.fromEntries(pedidoInicial));
  }
}

iniciar().catch(falha);
