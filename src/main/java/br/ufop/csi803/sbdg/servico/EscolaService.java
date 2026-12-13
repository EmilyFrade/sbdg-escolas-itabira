package br.ufop.csi803.sbdg.servico;

import br.ufop.csi803.sbdg.geo.GeoJson;
import br.ufop.csi803.sbdg.modelo.Escola;
import br.ufop.csi803.sbdg.repositorio.DominioDependenciaRepository;
import br.ufop.csi803.sbdg.repositorio.DominioSituacaoRepository;
import br.ufop.csi803.sbdg.repositorio.EscolaRepository;
import br.ufop.csi803.sbdg.repositorio.MunicipioRepository;
import br.ufop.csi803.sbdg.web.ErroNegocio;
import br.ufop.csi803.sbdg.web.EscolaRequisicao;
import br.ufop.csi803.sbdg.web.EscolaResposta;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class EscolaService {

    private final EscolaRepository escolas;
    private final MunicipioRepository municipios;
    private final DominioDependenciaRepository dependencias;
    private final DominioSituacaoRepository situacoes;
    private final EntityManager em;

    @Transactional(readOnly = true)
    public Page<EscolaResposta> listar(String nome, Integer codIbge, Pageable pagina) {
        return escolas.listar(Textos.paraBusca(nome), codIbge, pagina);
    }

    @Transactional(readOnly = true)
    public EscolaResposta buscar(Long codInep) {
        return escolas.buscar(codInep).orElseThrow(EscolaService::naoEncontrada);
    }

    public EscolaResposta incluir(EscolaRequisicao dados) {
        if (escolas.existsById(dados.codInep())) {
            throw ErroNegocio.conflito("codInep", "Já existe uma escola com este código INEP.");
        }
        Escola escola = new Escola();
        escola.setCodInep(dados.codInep());
        preencher(escola, dados);
        em.persist(escola);
        escolas.flush();
        return buscar(dados.codInep());
    }

    public EscolaResposta alterar(Long codInep, EscolaRequisicao dados) {
        Escola escola = escolas.findById(codInep).orElseThrow(EscolaService::naoEncontrada);
        if (!codInep.equals(dados.codInep())) {
            throw ErroNegocio.campo("codInep", "O código INEP não pode ser alterado.");
        }
        preencher(escola, dados);
        escolas.flush();
        return buscar(codInep);
    }

    public void excluir(Long codInep) {
        escolas.delete(escolas.findById(codInep).orElseThrow(EscolaService::naoEncontrada));
    }

    private void preencher(Escola escola, EscolaRequisicao dados) {
        Point ponto = GeoJson.lerPonto(dados.geom());
        Integer codIbge = municipios.buscarCodigoPorPonto(ponto.toText())
                .orElseThrow(() -> ErroNegocio.campo("geom", "O ponto está fora dos municípios cadastrados."));

        escola.setGeom(ponto);
        escola.setMunicipio(municipios.getReferenceById(codIbge));
        escola.setDependencia(dependencias.findById(dados.codDependencia())
                .orElseThrow(() -> ErroNegocio.campo("codDependencia", "Esta dependência administrativa não existe.")));
        escola.setSituacao(situacoes.findById(dados.codSituacao())
                .orElseThrow(() -> ErroNegocio.campo("codSituacao", "Esta situação de funcionamento não existe.")));
        escola.setNome(Textos.limpar(dados.nome()));
        escola.setLocalizacao(dados.localizacao());
        escola.setEndereco(Textos.limpar(dados.endereco()));
        escola.setBairro(Textos.limpar(dados.bairro()));
        escola.setCep(Textos.limpar(dados.cep()));
    }

    private static ErroNegocio naoEncontrada() {
        return ErroNegocio.naoEncontrado("Escola não encontrada.");
    }
}
