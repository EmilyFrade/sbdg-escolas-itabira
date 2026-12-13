// Para incluir uma tela nova no menu, acrescente uma linha aqui.
const MENU = [
  ['escolas.html', 'Escolas'],
  ['trechos.html', 'Trechos rodoviários'],
  ['municipios.html', 'Municípios'],
  ['importacao.html', 'Importação'],
  ['consultas.html', 'Consultas espaciais'],
];

function el(tag, props = {}, ...filhos) {
  const elemento = Object.assign(document.createElement(tag), props);
  elemento.append(...filhos.map((f) => f ?? ''));
  return elemento;
}

function montarMenu() {
  const pagina = location.pathname.split('/').pop().replace('-form', 's');
  const links = MENU.map(([url, texto]) => {
    const link = el('a', { href: url }, texto);
    if (url === pagina) link.setAttribute('aria-current', 'page');
    return link;
  });
  document.body.prepend(
    el('header', {}, el('strong', {}, 'Escolas da Microrregião de Itabira'), el('nav', {}, ...links)),
  );
}

async function api(metodo, url, corpo) {
  let resposta;
  try {
    resposta = await fetch('/api' + url, {
      method: metodo,
      // FormData (envio de arquivo) vai como multipart; o resto, como JSON
      headers: corpo && !(corpo instanceof FormData) ? { 'Content-Type': 'application/json' } : {},
      body: corpo instanceof FormData ? corpo : corpo ? JSON.stringify(corpo) : undefined,
    });
  } catch {
    throw { mensagem: 'Não foi possível falar com o servidor.', erros: {} };
  }
  if (resposta.status === 204) return null;
  const dados = await resposta.json().catch(() => ({}));
  if (!resposta.ok) {
    throw { mensagem: dados.mensagem ?? 'Ocorreu um erro inesperado no servidor.', erros: dados.erros ?? {} };
  }
  return dados;
}

let tempoAviso;
function avisar(texto, falha = false) {
  document.getElementById('aviso')?.remove();
  const aviso = el('div', { id: 'aviso', className: falha ? 'falha' : '', role: 'status' }, texto);
  document.body.append(aviso);
  clearTimeout(tempoAviso);
  tempoAviso = setTimeout(() => aviso.remove(), falha ? 8000 : 6000);
}

function irPara(url, texto) {
  sessionStorage.setItem('aviso', texto);
  location.href = url;
}

function confirmarExclusao(descricao) {
  return new Promise((resolver) => {
    const cancelar = el('button', { type: 'submit', value: '' }, 'Cancelar');
    const excluir = el('button', { type: 'submit', value: 'sim', className: 'perigo' }, 'Excluir');
    const dialogo = el('dialog', {},
      el('h2', {}, 'Excluir registro?'),
      el('p', {}, descricao),
      el('p', { className: 'dica' }, 'Esta ação não pode ser desfeita.'),
      el('form', { method: 'dialog', className: 'botoes' }, cancelar, excluir));
    dialogo.addEventListener('close', () => {
      dialogo.remove();
      resolver(dialogo.returnValue === 'sim');
    });
    document.body.append(dialogo);
    dialogo.showModal();
  });
}

function preencherSelect(select, itens, textoVazio) {
  select.replaceChildren(
    el('option', { value: '' }, textoVazio),
    ...itens.map((i) => el('option', { value: i.codigo }, i.descricao)),
  );
}

async function carregarMunicipios(select) {
  const municipios = await api('GET', '/municipios');
  preencherSelect(select, municipios.map((m) => ({ codigo: m.codIbge, descricao: m.nome })), 'Todos');
}

function montarListagem(rota, montarLinha, raiz = document) {
  const filtros = raiz.querySelector('#filtros');
  const corpo = raiz.querySelector('tbody');
  const rodape = raiz.querySelector('#paginacao');
  let pagina = 0;
  let pedido = 0;

  async function carregar() {
    const atual = ++pedido;
    const parametros = new URLSearchParams(new FormData(filtros));
    parametros.set('page', pagina);
    let dados;
    try {
      dados = await api('GET', `${rota}?${parametros}`);
    } catch (e) {
      avisar(e.mensagem, true);
      return;
    }
    if (atual !== pedido) return;

    const { totalElements, totalPages } = dados.page;
    if (pagina > 0 && pagina >= totalPages) {
      pagina = Math.max(0, totalPages - 1);
      carregar();
      return;
    }
    corpo.replaceChildren(...dados.content.map(montarLinha));
    if (!totalElements) {
      const colunas = raiz.querySelectorAll('thead th').length;
      corpo.append(el('tr', {}, el('td', { colSpan: colunas }, 'Nenhum registro encontrado.')));
    }
    const mudar = (passo) => () => { pagina += passo; carregar(); };
    rodape.replaceChildren(
      el('span', {}, `${totalElements} registro(s), página ${totalPages ? pagina + 1 : 0} de ${totalPages}`),
      el('span', {},
        el('button', { type: 'button', disabled: pagina === 0, onclick: mudar(-1) }, 'Anterior'),
        el('button', { type: 'button', disabled: pagina + 1 >= totalPages, onclick: mudar(1) }, 'Próxima')),
    );
  }

  let espera;
  filtros.addEventListener('input', () => {
    clearTimeout(espera);
    espera = setTimeout(() => { pagina = 0; carregar(); }, 300);
  });
  filtros.addEventListener('submit', (e) => e.preventDefault());
  carregar();
  return carregar;
}

function acoes(urlEdicao, rota, descricao, recarregar) {
  const excluir = async () => {
    if (!await confirmarExclusao(descricao)) return;
    try {
      await api('DELETE', rota);
      avisar('Registro excluído.');
    } catch (e) {
      avisar(e.mensagem, true);
    }
    recarregar();
  };
  return el('td', { className: 'acoes' },
    el('a', { className: 'botao', href: urlEdicao }, 'Editar'),
    el('button', { type: 'button', className: 'perigo', onclick: excluir }, 'Excluir'));
}

function mostrarErros(formulario, erros) {
  formulario.querySelectorAll('.erro').forEach((span) => {
    const texto = erros[span.dataset.campo] ?? '';
    span.textContent = texto;
    formulario.elements[span.dataset.campo]?.classList.toggle('invalido', texto !== '');
  });
  formulario.querySelector('.invalido')?.focus();
}

async function salvar(formulario, metodo, rota, dados) {
  const botao = formulario.querySelector('[type=submit]');
  botao.disabled = true;
  try {
    const salvo = await api(metodo, rota, dados);
    mostrarErros(formulario, {});
    return salvo;
  } catch (e) {
    mostrarErros(formulario, e.erros);
    avisar(e.mensagem, true);
    return null;
  } finally {
    botao.disabled = false;
  }
}

async function criarMapa(id) {
  const mapa = L.map(id).setView([-19.75, -43.15], 9);
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
  }).addTo(mapa);
  const municipios = await api('GET', '/municipios/limites');
  const limites = L.geoJSON(
    municipios.map((m) => ({ type: 'Feature', properties: { nome: m.nome }, geometry: m.geom })),
    {
      pmIgnore: true,
      snapIgnore: true,
      style: { color: '#14624b', weight: 1.5, fillOpacity: 0.04 },
      onEachFeature: (f, camada) => camada.bindTooltip(el('span', {}, f.properties.nome), { sticky: true }),
    },
  ).addTo(mapa);
  // Sem animação: um zoom em andamento faria o Leaflet ignorar o próximo enquadramento
  if (municipios.length) mapa.fitBounds(limites.getBounds(), { animate: false });
  return mapa;
}

montarMenu();
const avisoPendente = sessionStorage.getItem('aviso');
if (avisoPendente) {
  sessionStorage.removeItem('aviso');
  avisar(avisoPendente);
}
