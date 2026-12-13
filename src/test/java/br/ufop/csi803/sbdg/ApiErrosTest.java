package br.ufop.csi803.sbdg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Todo erro da API sai no formato {"mensagem", "erros"}, apontando o campo. */
class ApiErrosTest extends TesteIntegracao {

    @Value("${local.server.port}")
    int porta;

    @Autowired
    JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void paginaNegativaETamanhoDemais() throws Exception {
        assertErro(get("/api/escolas?page=-1"), 400, "page");
        assertErro(get("/api/trechos?size=1000"), 400, "size");
        assertErro(get("/api/importacoes/1/itens?size=0"), 400, "size");
    }

    @Test
    void dominioInexistenteApontaOCampo() throws Exception {
        String escola = """
                {"codInep": 31000098, "nome": "X", "codDependencia": 9, "codSituacao": 1, "localizacao": "urbana",
                 "endereco": "Rua", "geom": {"type": "Point", "coordinates": [-43.25, -19.66]}}""";
        HttpResponse<String> resposta = http.send(HttpRequest.newBuilder(uri("/api/escolas"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(escola)).build(), HttpResponse.BodyHandlers.ofString());
        assertErro(resposta, 400, "codDependencia");
    }

    @Test
    void regraEspacialVioladaApontaOTracado() throws Exception {
        // Linha que cruza a si mesma, inteira em Itabira: passa pela RT e cai na R9 (ck_trecho_simples)
        String trecho = """
                {"codJurisdicao": "E", "codSuperficie": "PAV", "geom": {"type": "LineString",
                 "coordinates": [[-43.29, -19.61], [-43.21, -19.69], [-43.21, -19.61], [-43.29, -19.69]]}}""";
        HttpResponse<String> resposta = http.send(HttpRequest.newBuilder(uri("/api/trechos"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(trecho)).build(), HttpResponse.BodyHandlers.ofString());
        assertErro(resposta, 400, "geom");
    }

    @Test
    void parametroInvalidoDaConsulta() throws Exception {
        assertErro(get("/api/consultas/isoladas?distancia=5&rurais=abc"), 400, "rurais");
    }

    private void assertErro(HttpResponse<String> resposta, int status, String campo) {
        assertEquals(status, resposta.statusCode(), resposta.body());
        JsonNode corpo = json.readTree(resposta.body());
        assertTrue(corpo.has("mensagem"), resposta.body());
        assertTrue(corpo.get("erros").has(campo), resposta.body());
    }

    private HttpResponse<String> get(String caminho) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(uri(caminho)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String caminho) {
        return URI.create("http://localhost:" + porta + caminho);
    }
}
