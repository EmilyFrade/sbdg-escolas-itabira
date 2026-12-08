package br.ufop.csi803.sbdg.web;

import java.util.Map;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Erro previsto, com mensagem pronta para mostrar ao usuário. */
@Getter
public class ErroNegocio extends RuntimeException {

    private final HttpStatus status;
    private final Map<String, String> erros;

    private ErroNegocio(HttpStatus status, String mensagem, Map<String, String> erros) {
        super(mensagem);
        this.status = status;
        this.erros = erros;
    }

    public static ErroNegocio campo(String campo, String mensagem) {
        return new ErroNegocio(HttpStatus.BAD_REQUEST, mensagem, Map.of(campo, mensagem));
    }

    public static ErroNegocio conflito(String campo, String mensagem) {
        return new ErroNegocio(HttpStatus.CONFLICT, mensagem, Map.of(campo, mensagem));
    }

    public static ErroNegocio naoEncontrado(String mensagem) {
        return new ErroNegocio(HttpStatus.NOT_FOUND, mensagem, Map.of());
    }
}
