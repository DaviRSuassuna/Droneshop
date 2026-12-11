package br.com.droneshop.catalogo.service;

import static br.com.droneshop.testes.Api.anonimo;
import static org.hamcrest.Matchers.equalTo;

import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

@QuarkusTest
@TestProfile(CargaDemoDesligadaTest.Perfil.class)
@Tag("carga-demo")
class CargaDemoDesligadaTest {

    public static class Perfil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return CargaDemoLigadaTest.configuracao("aeria_demo_desligada", false);
        }
    }

    @Test
    void sobeComCatalogoVazio() {
        anonimo().when().get("/loja/produtos").then().statusCode(200)
                .body("totalItems", equalTo(0));
        anonimo().when().get(CargaDemoLigadaTest.PRODUTO_DEMO).then().statusCode(404);
    }
}
