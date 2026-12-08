package br.ufop.csi803.sbdg.repositorio;

import br.ufop.csi803.sbdg.modelo.Municipio;
import br.ufop.csi803.sbdg.web.MunicipioResumo;
import java.util.List;
import java.util.Optional;
import org.locationtech.jts.geom.Point;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MunicipioRepository extends JpaRepository<Municipio, Integer> {

    @Query("""
            select new br.ufop.csi803.sbdg.web.MunicipioResumo(
                m.codIbge, m.nome, m.uf, m.regiaoImediata, m.areaKm2, m.populacao)
            from Municipio m order by m.nome""")
    List<MunicipioResumo> listar();

    @Query("select m.codIbge from Municipio m where st_within(:ponto, m.geom) = true")
    Optional<Integer> buscarCodigoPorPonto(Point ponto);

    /**
     * Município que contém a linha inteira, com 1 m de tolerância (mesmo critério da
     * validação da base original, em que cada trecho foi cortado no limite municipal).
     */
    @Query(nativeQuery = true, value = """
            WITH linha AS (SELECT ST_GeomFromText(:wkt, 4674) AS geom)
            SELECT m.cod_ibge
            FROM municipio m CROSS JOIN linha l
            WHERE ST_Intersects(m.geom, l.geom)
              AND ST_CoveredBy(CAST(l.geom AS geography), ST_Buffer(CAST(m.geom AS geography), 1))
            ORDER BY ST_Length(ST_Intersection(m.geom, l.geom)) DESC
            LIMIT 1""")
    Optional<Integer> buscarCodigoPorLinha(String wkt);
}
