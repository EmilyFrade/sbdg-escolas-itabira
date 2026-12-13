package br.ufop.csi803.sbdg.servico;

import br.ufop.csi803.sbdg.geo.GeoJson;
import br.ufop.csi803.sbdg.modelo.TrechoRodoviario;
import br.ufop.csi803.sbdg.repositorio.DominioJurisdicaoRepository;
import br.ufop.csi803.sbdg.repositorio.DominioSuperficieRepository;
import br.ufop.csi803.sbdg.repositorio.MunicipioRepository;
import br.ufop.csi803.sbdg.repositorio.TrechoRodoviarioRepository;
import br.ufop.csi803.sbdg.web.ErroNegocio;
import br.ufop.csi803.sbdg.web.TrechoRequisicao;
import br.ufop.csi803.sbdg.web.TrechoResposta;
import br.ufop.csi803.sbdg.web.TrechoResumo;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.MultiLineString;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class TrechoService {

    private final TrechoRodoviarioRepository trechos;
    private final MunicipioRepository municipios;
    private final DominioJurisdicaoRepository jurisdicoes;
    private final DominioSuperficieRepository superficies;

    @Transactional(readOnly = true)
    public Page<TrechoResumo> listar(String busca, Integer codIbge, Pageable pagina) {
        return trechos.listar(Textos.paraBusca(busca), codIbge, pagina);
    }

    @Transactional(readOnly = true)
    public TrechoResposta buscar(Integer idTrecho) {
        TrechoResumo atributos = trechos.buscar(idTrecho).orElseThrow(TrechoService::naoEncontrado);
        return new TrechoResposta(atributos, trechos.buscarGeometria(idTrecho));
    }

    public TrechoResposta incluir(TrechoRequisicao dados) {
        TrechoRodoviario trecho = new TrechoRodoviario();
        preencher(trecho, dados);
        trechos.saveAndFlush(trecho);
        return buscar(trecho.getIdTrecho());
    }

    public TrechoResposta alterar(Integer idTrecho, TrechoRequisicao dados) {
        TrechoRodoviario trecho = trechos.findById(idTrecho).orElseThrow(TrechoService::naoEncontrado);
        preencher(trecho, dados);
        trechos.flush();
        return buscar(idTrecho);
    }

    public void excluir(Integer idTrecho) {
        trechos.delete(trechos.findById(idTrecho).orElseThrow(TrechoService::naoEncontrado));
    }

    private void preencher(TrechoRodoviario trecho, TrechoRequisicao dados) {
        MultiLineString linha = GeoJson.lerLinha(dados.geom());
        Integer codIbge = municipios.buscarCodigoPorLinha(linha.toText())
                .orElseThrow(() -> ErroNegocio.campo("geom",
                        "O traçado deve ficar inteiro dentro de um único município. "
                                + "Se a rodovia cruza a divisa, cadastre um trecho para cada município."));

        trecho.setGeom(linha);
        trecho.setMunicipio(municipios.getReferenceById(codIbge));
        trecho.setJurisdicao(jurisdicoes.findById(dados.codJurisdicao())
                .orElseThrow(() -> ErroNegocio.campo("codJurisdicao", "Esta jurisdição não existe.")));
        trecho.setSuperficie(superficies.findById(dados.codSuperficie())
                .orElseThrow(() -> ErroNegocio.campo("codSuperficie", "Esta superfície não existe.")));
        trecho.setCodigo(Textos.limpar(dados.codigo()));
        trecho.setCodigoSnv(Textos.limpar(dados.codigoSnv()));
        trecho.setTipoTrecho(Textos.limpar(dados.tipoTrecho()));
        trecho.setLocalInicial(Textos.limpar(dados.localInicial()));
        trecho.setLocalFinal(Textos.limpar(dados.localFinal()));
    }

    private static ErroNegocio naoEncontrado() {
        return ErroNegocio.naoEncontrado("Trecho não encontrado.");
    }
}
