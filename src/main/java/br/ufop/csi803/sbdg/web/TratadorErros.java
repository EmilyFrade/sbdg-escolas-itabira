package br.ufop.csi803.sbdg.web;

import java.util.LinkedHashMap;
import java.util.Map;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Todo erro da API sai como {"mensagem": "...", "erros": {"campo": "..."}}. */
@RestControllerAdvice
public class TratadorErros {

    public record Erro(String mensagem, Map<String, String> erros) {
    }

    @ExceptionHandler
    ResponseEntity<Erro> negocio(ErroNegocio e) {
        return ResponseEntity.status(e.getStatus()).body(new Erro(e.getMessage(), e.getErros()));
    }

    @ExceptionHandler
    ResponseEntity<Erro> validacao(MethodArgumentNotValidException e) {
        Map<String, String> erros = new LinkedHashMap<>();
        e.getFieldErrors().forEach(f -> erros.putIfAbsent(f.getField(), f.getDefaultMessage()));
        return ResponseEntity.badRequest().body(new Erro("Corrija os campos indicados.", erros));
    }

    @ExceptionHandler
    ResponseEntity<Erro> integridade(DataIntegrityViolationException e) {
        String restricao = e.getCause() instanceof ConstraintViolationException c ? c.getConstraintName() : null;
        String mensagem = "ck_trecho_extensao".equals(restricao)
                ? "O traçado é curto demais."
                : "Os dados não atendem às regras do banco.";
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new Erro(mensagem, Map.of()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Erro> formato(Exception e) {
        return ResponseEntity.badRequest().body(new Erro("Há um valor em formato inválido na requisição.", Map.of()));
    }
}
