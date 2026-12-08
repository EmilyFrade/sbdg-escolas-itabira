const idTrecho = new URLSearchParams(location.search).get('id');
const formulario = document.getElementById('formulario');
const campos = formulario.elements;
let mapa;
let linha;
let geomOriginal; // enviada de volta se o traçado não for mexido

function usarLinha(camada) {
  linha?.remove();
  linha = camada;
  geomOriginal = null;
  camada.on('pm:edit', () => { geomOriginal = null; });
  camada.on('pm:remove', () => { linha = null; geomOriginal = null; });
}

async function iniciar() {
  const [jurisdicoes, superficies] = await Promise.all([
    api('GET', '/dominios/jurisdicoes'),
    api('GET', '/dominios/superficies'),
  ]);
  preencherSelect(campos.codJurisdicao, jurisdicoes, 'Selecione');
  preencherSelect(campos.codSuperficie, superficies, 'Selecione');

  mapa = await criarMapa('mapa');
  mapa.pm.setLang('pt_br');
  mapa.pm.addControls({
    position: 'topleft',
    drawMarker: false,
    drawCircleMarker: false,
    drawCircle: false,
    drawRectangle: false,
    drawPolygon: false,
    drawText: false,
    dragMode: false,
    cutPolygon: false,
    rotateMode: false,
  });
  mapa.pm.setGlobalOptions({
    limitMarkersToCount: 40,
    pathOptions: { color: '#c2410c', weight: 4 },
  });
  mapa.on('pm:create', (e) => usarLinha(e.layer));

  if (idTrecho) {
    const trecho = await api('GET', `/trechos/${idTrecho}`);
    document.querySelector('h1').textContent = 'Editar trecho rodoviário';
    document.getElementById('calculados').textContent =
      `Município atual: ${trecho.municipio}. Extensão atual: ${trecho.extensaoKm.toLocaleString('pt-BR')} km.`;
    for (const nome of ['codigo', 'codigoSnv', 'tipoTrecho', 'localInicial', 'localFinal', 'codJurisdicao', 'codSuperficie']) {
      campos[nome].value = trecho[nome] ?? '';
    }
    const coordenadas = L.GeoJSON.coordsToLatLngs(trecho.geom.coordinates, 1);
    usarLinha(L.polyline(coordenadas, { color: '#c2410c', weight: 4 }).addTo(mapa));
    geomOriginal = trecho.geom;
    mapa.fitBounds(linha.getBounds(), { padding: [30, 30], animate: false });
  }
  formulario.querySelector('[type=submit]').disabled = false;
}

formulario.addEventListener('submit', async (evento) => {
  evento.preventDefault();
  const dados = Object.fromEntries(new FormData(formulario));
  dados.geom = geomOriginal ?? linha?.toGeoJSON(9).geometry ?? null;
  const salvo = idTrecho
    ? await salvar(formulario, 'PUT', `/trechos/${idTrecho}`, dados)
    : await salvar(formulario, 'POST', '/trechos', dados);
  if (salvo) {
    irPara('trechos.html', `Trecho salvo em ${salvo.municipio}, com ${salvo.extensaoKm.toLocaleString('pt-BR')} km.`);
  }
});

iniciar().catch((e) => avisar(e.mensagem ?? 'Não foi possível carregar a tela.', true));
