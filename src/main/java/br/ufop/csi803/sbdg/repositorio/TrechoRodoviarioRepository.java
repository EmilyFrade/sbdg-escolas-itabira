package br.ufop.csi803.sbdg.repositorio;

import br.ufop.csi803.sbdg.modelo.TrechoRodoviario;
import br.ufop.csi803.sbdg.web.TrechoResumo;
import java.util.Optional;
import org.locationtech.jts.geom.MultiLineString;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TrechoRodoviarioRepository extends JpaRepository<TrechoRodoviario, Integer> {

    String SELECT = """
            select new br.ufop.csi803.sbdg.web.TrechoResumo(
                t.idTrecho, m.codIbge, m.nome, t.codigo, t.codigoSnv, t.tipoTrecho, t.localInicial, t.localFinal,
                j.codigo, j.descricao, s.codigo, s.descricao, t.extensaoKm)
            from TrechoRodoviario t join t.municipio m join t.jurisdicao j join t.superficie s
            """;

    /** Busca no código da rodovia e nos locais; o texto deve vir de Textos.paraBusca. */
    String FILTRO = """
            where cast(function('translate',
                    lower(concat(coalesce(t.codigo, ''), ' ', coalesce(t.localInicial, ''), ' ', coalesce(t.localFinal, ''))),
                    'áàâãéêíóôõúüç', 'aaaaeeiooouuc') as String) like concat('%', :busca, '%')
              and (:codIbge is null or t.municipio.codIbge = :codIbge)
            """;

    @Query(value = SELECT + FILTRO + " order by t.codigo nulls last, t.idTrecho",
            countQuery = "select count(t) from TrechoRodoviario t " + FILTRO)
    Page<TrechoResumo> listar(String busca, Integer codIbge, Pageable pagina);

    @Query(SELECT + " where t.idTrecho = :idTrecho")
    Optional<TrechoResumo> buscar(Integer idTrecho);

    @Query("select t.geom from TrechoRodoviario t where t.idTrecho = :idTrecho")
    MultiLineString buscarGeometria(Integer idTrecho);
}
