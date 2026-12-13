package br.ufop.csi803.sbdg.servico;

import java.text.Normalizer;
import java.util.Locale;

final class Textos {

    private Textos() {
    }

    static String limpar(String texto) {
        return texto == null || texto.isBlank() ? null : texto.strip();
    }

    /**
     * Texto da busca sem acentos e em minúsculas, para comparar com
     * {@code translate(lower(coluna), ...)}. Os curingas do LIKE ({@code %} e {@code _}) e a
     * barra viram texto comum: as consultas usam {@code ESCAPE '\'}.
     */
    static String paraBusca(String texto) {
        if (texto == null) {
            return "";
        }
        return Normalizer.normalize(texto.strip(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
