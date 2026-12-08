package br.ufop.csi803.sbdg.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

@Getter
@Entity
@Table(name = "dominio_dependencia")
public class DominioDependencia {

    @Id
    @Column(name = "cod_dependencia")
    private Short codigo;

    private String descricao;
}
