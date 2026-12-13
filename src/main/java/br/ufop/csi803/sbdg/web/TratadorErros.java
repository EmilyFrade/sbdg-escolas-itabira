package br.ufop.csi803.sbdg.web;

import java.util.LinkedHashMap;
import java.util.Map;
import org.hibernate.exception.ConstraintViolationException;
import org.postgresql.util.PSQLException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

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

    /** Parâmetros da URL validados no controller, como page e size. */
    @ExceptionHandler
    ResponseEntity<Erro> validacaoParametros(HandlerMethodValidationException e) {
        Map<String, String> erros = new LinkedHashMap<>();
        e.getParameterValidationResults().forEach(r -> r.getResolvableErrors().stream()
                .map(MessageSourceResolvable::getDefaultMessage)
                .findFirst()
                .ifPresent(m -> erros.putIfAbsent(r.getMethodParameter().getParameterName(), m)));
        String mensagem = erros.size() == 1 ? erros.values().iterator().next() : "Corrija os parâmetros indicados.";
        return ResponseEntity.badRequest().body(new Erro(mensagem, erros));
    }

    @ExceptionHandler
    ResponseEntity<Erro> integridade(DataIntegrityViolationException e) {
        String restricao = restricao(e);
        String geometria = switch (restricao == null ? "" : restricao) {
            case "ck_trecho_extensao" -> "O traçado é curto demais.";
            case "ck_trecho_simples" -> "O traçado não pode cruzar a si mesmo (R9: a linha deve ser simples).";
            case "rt_escola_municipio" -> "A escola deve ficar dentro do município (restrição RT).";
            case "rt_trecho_municipio" -> "O trecho deve ficar inteiro dentro de um único município (restrição RT).";
            default -> null;
        };
        // Regra espacial violada: erro de validação no campo geom, para o formulário marcar o mapa
        if (geometria != null) {
            return ResponseEntity.badRequest().body(new Erro(geometria, Map.of("geom", geometria)));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new Erro("Os dados não atendem às regras do banco.", Map.of()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Erro> formato(Exception e) {
        return ResponseEntity.badRequest().body(new Erro("Há um valor em formato inválido na requisição.", Map.of()));
    }

    @ExceptionHandler
    ResponseEntity<Erro> tamanho(MaxUploadSizeExceededException e) {
        String mensagem = "O arquivo passa do limite de 20 MB.";
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(new Erro(mensagem, Map.of("arquivo", mensagem)));
    }

    /**
     * Nome da restrição violada. Pelo JPA a causa é a exceção do Hibernate; pelo
     * JdbcTemplate (importação), é a PSQLException do driver.
     */
    public static String restricao(Throwable e) {
        for (Throwable c = e; c != null; c = c.getCause()) {
            if (c instanceof ConstraintViolationException h && h.getConstraintName() != null) {
                return h.getConstraintName();
            }
            if (c instanceof PSQLException p && p.getServerErrorMessage() != null) {
                return p.getServerErrorMessage().getConstraint();
            }
        }
        return null;
    }
}
