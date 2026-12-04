package br.com.droneshop.identidade;

import static br.com.droneshop.testes.Api.como;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

/** Perfil e endereço com os campos do protótipo (conta-perfil.html, conta-enderecos.html). */
@QuarkusTest
@Tag("issue-perfil-prototipo")
class PerfilPrototipoResourceTest {

    @Test
    void perfilGuardaNascimentoEPerfilDePiloto() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        Map<String, Object> p = new HashMap<>();
        p.put("nome", "Marina Ribeiro");
        p.put("telefone", "63988124477");
        p.put("dataNascimento", "1992-03-14");
        p.put("idPerfilPiloto", 1);
        como(cli.token()).contentType(ContentType.JSON).body(p).when().put("/conta/perfil").then().statusCode(204);
        como(cli.token()).when().get("/conta/perfil").then().statusCode(200)
                .body("dataNascimento", equalTo("1992-03-14"))
                .body("perfilPiloto.nome", equalTo("PROFISSIONAL"));
    }

    @Test
    void perfilDePilotoInvalidoDa400() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        como(cli.token()).contentType(ContentType.JSON)
                .body(Map.of("nome", "Marina", "telefone", "63988124477", "idPerfilPiloto", 99))
                .when().put("/conta/perfil").then().statusCode(400).body("errors.field", hasItem("idPerfilPiloto"));
    }

    @Test
    void trocarSenhaRegistraAData() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        como(cli.token()).contentType(ContentType.JSON)
                .body(Map.of("senhaAtual", cli.senha(), "senhaNova", "NovaSenha123"))
                .when().put("/conta/senha").then().statusCode(204);
        como(cli.token()).when().get("/conta/perfil").then().statusCode(200).body("senhaAlteradaEm", notNullValue());
    }

    @Test
    void enderecoGuardaQuemRecebeTelefoneECobrancaUnica() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        long primeiro = Fixtures.enderecoCliente(cli);
        Map<String, Object> e = new HashMap<>();
        e.put("apelido", "Estúdio");
        e.put("cep", Fixtures.CEP_DESTINO);
        e.put("logradouro", "Av. JK");
        e.put("numero", "1120");
        e.put("bairro", "Plano Diretor Sul");
        e.put("idMunicipio", Fixtures.idPalmas());
        e.put("principal", false);
        e.put("destinatario", "Aeria Studio Ltda.");
        e.put("telefone", "(63) 3214-2200");
        e.put("cobranca", true);
        long segundo = como(cli.token()).contentType(ContentType.JSON).body(e).when().post("/conta/enderecos")
                .then().statusCode(200).body("destinatario", equalTo("Aeria Studio Ltda."))
                .body("telefone", equalTo("6332142200")).extract().jsonPath().getLong("id");
        como(cli.token()).when().get("/conta/enderecos").then().statusCode(200)
                .body("find { it.id == " + segundo + " }.cobranca", equalTo(true))
                .body("find { it.id == " + primeiro + " }.cobranca", equalTo(false));
    }
}
