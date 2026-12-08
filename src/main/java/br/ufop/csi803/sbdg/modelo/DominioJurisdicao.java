package br.ufop.csi803.sbdg.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "dominio_jurisdicao")
public class DominioJurisdicao {

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "cod_jurisdicao", length = 1)
    private String codigo;

    private String descricao;
}
