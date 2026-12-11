package br.com.droneshop.catalogo.service;

import static br.com.droneshop.testes.Api.anonimo;
import static br.com.droneshop.testes.Api.como;
import static br.com.droneshop.testes.Api.login;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Api;
import io.agroal.api.AgroalDataSource;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;

@QuarkusTest
@TestProfile(CargaDemoLigadaTest.Perfil.class)
@Tag("carga-demo")
class CargaDemoLigadaTest {

    static final String PRODUTO_DEMO = "/loja/produtos/falcon-x2-pro";

    public static class Perfil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return configuracao("aeria_demo_ligada", true);
        }
    }

    static Map<String, String> configuracao(String banco, boolean habilitada) {
        return Map.of(
                "quarkus.datasource.devservices.enabled", "true",
                "quarkus.datasource.devservices.db-name", banco,
                "quarkus.datasource.devservices.reuse", "false",
                "quarkus.hibernate-orm.database.generation", "none",
                "quarkus.hibernate-orm.sql-load-script", "no-file",
                "quarkus.flyway.migrate-at-start", "true",
                "aeria.dados.demonstracao", Boolean.toString(habilitada));
    }

    @Inject
    CargaDemo carga;

    @Inject
    AgroalDataSource banco;

    @Test
    void carregaNaSubidaEReaproveitaOsRegistrosDoFlyway() throws SQLException {
        String imagem = anonimo().when().get(PRODUTO_DEMO).then().statusCode(200)
                .body("slug", equalTo("falcon-x2-pro"))
                .extract().path("imagemPrincipal");
        anonimo().when().get(imagem).then().statusCode(200).contentType("image/webp");

        String admin = login(Api.ADMIN_EMAIL, Api.ADMIN_SENHA);
        como(admin).when().get("/admin/configuracao").then().statusCode(200);
        String cliente = login(Api.CLIENTE_EMAIL, Api.CLIENTE_SENHA);
        como(cliente).when().get("/conta/pedidos").then().statusCode(200);

        assertEquals(1L, consultarNumero("select count(*) from template_notificacao"
                + " where codigo = 'PEDIDO_CONFIRMADO' and versao = 1"));
        assertEquals(1L, consultarNumero("select count(*) from template_notificacao"
                + " where codigo = 'DEVOLUCAO_ATUALIZADA' and versao = 1"));
        assertTrue(consultarNumero("select nextval('configuracao_loja_id_seq')") > 1);

        long produtos = consultarNumero("select count(*) from produto");
        carga.aoSubir(new StartupEvent());
        assertEquals(produtos, consultarNumero("select count(*) from produto"));
    }

    private long consultarNumero(String sql) throws SQLException {
        try (var conexao = banco.getConnection(); var comando = conexao.createStatement();
                var resultado = comando.executeQuery(sql)) {
            resultado.next();
            return resultado.getLong(1);
        }
    }
}
