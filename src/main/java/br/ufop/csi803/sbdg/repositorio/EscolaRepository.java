package br.ufop.csi803.sbdg.repositorio;

import br.ufop.csi803.sbdg.modelo.Escola;
import br.ufop.csi803.sbdg.web.EscolaResposta;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EscolaRepository extends JpaRepository<Escola, Long> {

    String SELECT = """
            select new br.ufop.csi803.sbdg.web.EscolaResposta(
                e.codInep, e.nome, m.codIbge, m.nome, d.codigo, d.descricao, s.codigo, s.descricao,
                e.localizacao, e.endereco, e.bairro, e.cep, e.dtAtualizacao, e.geom)
            from Escola e join e.municipio m join e.dependencia d join e.situacao s
            """;

    /** O nome deve vir em minúsculas e sem acentos (ver Textos.paraBusca). */
    String FILTRO = """
            where cast(function('translate', lower(e.nome), 'áàâãéêíóôõúüç', 'aaaaeeiooouuc') as String)
                    like concat('%', :nome, '%')
              and (:codIbge is null or e.municipio.codIbge = :codIbge)
            """;

    @Query(value = SELECT + FILTRO + " order by e.nome, e.codInep",
            countQuery = "select count(e) from Escola e " + FILTRO)
    Page<EscolaResposta> listar(String nome, Integer codIbge, Pageable pagina);

    @Query(SELECT + " where e.codInep = :codInep")
    Optional<EscolaResposta> buscar(Long codInep);
}
