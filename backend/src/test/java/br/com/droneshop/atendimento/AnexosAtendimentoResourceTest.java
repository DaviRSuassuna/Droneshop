package br.com.droneshop.atendimento;

import static br.com.droneshop.testes.Api.como;
import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

/** Fotos e vídeo na avaliação e no chamado, título e uso principal da avaliação (protótipo). */
@QuarkusTest
@Tag("issue-anexos-atendimento")
class AnexosAtendimentoResourceTest {

    static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0 };

    static long anexo(String token) {
        return como(token).multiPart("arquivo", "foto.png", PNG, "image/png").when().post("/conta/anexos")
                .then().statusCode(200).body("url", notNullValue()).extract().jsonPath().getLong("id");
    }

    @Test
    void recusaArquivoComConteudoDiferenteDaExtensao() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        como(c.token()).multiPart("arquivo", "foto.png", "texto".getBytes(), "image/png").when()
                .post("/conta/anexos").then().statusCode(400).body("errors.field", hasItem("arquivo"));
        como(c.token()).multiPart("arquivo", "virus.exe", PNG, "application/octet-stream").when()
                .post("/conta/anexos").then().statusCode(400);
    }

    @Test
    void avaliacaoLevaTituloUsoEFotos() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        Fixtures.ProdutoCriado p = Fixtures.criarAcessorio(300.0, 5);
        long idAnexo = anexo(c.token());
        Map<String, Object> a = new HashMap<>();
        a.put("nota", 5);
        a.put("titulo", "Bateria que dura");
        a.put("comentario", "Rende bem.");
        a.put("usoPrincipal", "Filmagem e viagem");
        a.put("idsAnexos", List.of(idAnexo));
        String url = como(c.token()).contentType(ContentType.JSON).body(a)
                .when().post("/loja/produtos/{slug}/avaliacoes", p.slug()).then().statusCode(200)
                .body("titulo", equalTo("Bateria que dura"))
                .body("usoPrincipal", equalTo("Filmagem e viagem"))
                .body("anexos[0].contentType", equalTo("image/png"))
                .extract().jsonPath().getString("anexos[0].url");
        given().when().get(url).then().statusCode(200).contentType("image/png");
    }

    @Test
    void anexoJaUsadoOuDeOutroClienteDa400() {
        Fixtures.Cliente dono = Fixtures.novoCliente();
        long idAnexo = anexo(dono.token());
        Fixtures.Cliente outro = Fixtures.novoCliente();
        Map<String, Object> a = new HashMap<>();
        a.put("nota", 4);
        a.put("titulo", "Ok");
        a.put("comentario", "Ok");
        a.put("idsAnexos", List.of(idAnexo));
        como(outro.token()).contentType(ContentType.JSON).body(a)
                .when().post("/loja/produtos/{slug}/avaliacoes", Fixtures.criarAcessorio(300.0, 5).slug())
                .then().statusCode(400).body("errors.field", hasItem("idsAnexos"));
    }

    @Test
    void chamadoLevaOsAnexosNaPrimeiraMensagem() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long idAnexo = anexo(c.token());
        Map<String, Object> ch = new HashMap<>();
        ch.put("assunto", "Gimbal tremendo");
        ch.put("mensagem", "Segue o vídeo.");
        ch.put("idsAnexos", List.of(idAnexo));
        como(c.token()).contentType(ContentType.JSON).body(ch).when().post("/chamados").then().statusCode(200)
                .body("mensagens[0].anexos[0].nome", equalTo("foto.png"));
    }

    @Test
    void avaliacoesDoGrupoTrazemContagensEDistribuicao() {
        Fixtures.ProdutoCriado p = Fixtures.criarAcessorio(300.0, 5);
        given().when().get("/loja/produtos/{slug}/avaliacoes", p.slug()).then().statusCode(200)
                .body("distribuicao.size()", equalTo(5))
                .body("quantidadeDoProduto", equalTo(0));
    }
}
