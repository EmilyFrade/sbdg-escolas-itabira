package br.ufop.csi803.sbdg.repositorio;

import br.ufop.csi803.sbdg.modelo.Municipio;
import br.ufop.csi803.sbdg.web.MunicipioResumo;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MunicipioRepository extends JpaRepository<Municipio, Integer> {

    @Query("""
            select new br.ufop.csi803.sbdg.web.MunicipioResumo(
                m.codIbge, m.nome, m.uf, m.regiaoImediata, m.areaKm2, m.populacao)
            from Municipio m order by m.nome""")
    List<MunicipioResumo> listar();

    /** Município que contém o ponto (V4, fn_municipio_do_ponto: RT "contido em"). */
    @Query(nativeQuery = true, value = "SELECT fn_municipio_do_ponto(ST_GeomFromText(:wkt, 4674))")
    Optional<Integer> buscarCodigoPorPonto(String wkt);

    /** Município que contém a linha inteira, com 1 m de tolerância (V4, fn_municipio_da_linha). */
    @Query(nativeQuery = true, value = "SELECT fn_municipio_da_linha(ST_GeomFromText(:wkt, 4674))")
    Optional<Integer> buscarCodigoPorLinha(String wkt);
}
