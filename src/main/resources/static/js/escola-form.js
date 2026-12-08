const codInep = new URLSearchParams(location.search).get('cod');
const formulario = document.getElementById('formulario');
const campos = formulario.elements;
let mapa;
let marcador;

function marcar(posicao) {
  if (marcador) {
    marcador.setLatLng(posicao);
  } else {
    marcador = L.marker(posicao, { draggable: true }).addTo(mapa);
    marcador.on('drag', mostrarCoordenadas);
  }
  mostrarCoordenadas();
}

function mostrarCoordenadas() {
  const { lat, lng } = marcador.getLatLng();
  document.getElementById('coordenadas').textContent = `Latitude ${lat.toFixed(6)}, longitude ${lng.toFixed(6)}`;
}

async function iniciar() {
  const [dependencias, situacoes] = await Promise.all([
    api('GET', '/dominios/dependencias'),
    api('GET', '/dominios/situacoes'),
  ]);
  preencherSelect(campos.codDependencia, dependencias, 'Selecione');
  preencherSelect(campos.codSituacao, situacoes, 'Selecione');

  mapa = await criarMapa('mapa');
  mapa.on('click', (e) => marcar(e.latlng));

  if (codInep) {
    const escola = await api('GET', `/escolas/${codInep}`);
    document.querySelector('h1').textContent = 'Editar escola';
    document.getElementById('municipio').textContent = `Município atual: ${escola.municipio}.`;
    for (const nome of ['codInep', 'nome', 'codDependencia', 'codSituacao', 'localizacao', 'endereco', 'bairro', 'cep']) {
      campos[nome].value = escola[nome] ?? '';
    }
    campos.codInep.readOnly = true;
    const [lng, lat] = escola.geom.coordinates;
    marcar([lat, lng]);
    mapa.setView([lat, lng], 15);
  }
  formulario.querySelector('[type=submit]').disabled = false;
}

formulario.addEventListener('submit', async (evento) => {
  evento.preventDefault();
  const dados = Object.fromEntries(new FormData(formulario));
  dados.cep = dados.cep.replace(/[\s.-]/g, '');
  for (const nome of ['codInep', 'codDependencia', 'codSituacao', 'localizacao']) {
    dados[nome] = dados[nome] || null;
  }
  if (marcador) {
    const { lat, lng } = marcador.getLatLng().wrap();
    dados.geom = { type: 'Point', coordinates: [lng, lat] };
  }
  const salva = codInep
    ? await salvar(formulario, 'PUT', `/escolas/${codInep}`, dados)
    : await salvar(formulario, 'POST', '/escolas', dados);
  if (salva) irPara('escolas.html', `Escola salva em ${salva.municipio}.`);
});

iniciar().catch((e) => avisar(e.mensagem ?? 'Não foi possível carregar a tela.', true));
