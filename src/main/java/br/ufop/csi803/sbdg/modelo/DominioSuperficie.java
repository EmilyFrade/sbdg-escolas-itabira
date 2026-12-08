package br.ufop.csi803.sbdg.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

@Getter
@Entity
@Table(name = "dominio_superficie")
public class DominioSuperficie {

    @Id
    @Column(name = "cod_superficie", length = 3)
    private String codigo;

    private String descricao;
}
