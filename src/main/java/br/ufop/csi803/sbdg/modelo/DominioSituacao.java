package br.ufop.csi803.sbdg.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

@Getter
@Entity
@Table(name = "dominio_situacao")
public class DominioSituacao {

    @Id
    @Column(name = "cod_situacao")
    private Short codigo;

    private String descricao;
}
