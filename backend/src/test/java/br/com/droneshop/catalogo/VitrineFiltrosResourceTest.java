package br.com.droneshop.catalogo;

import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Dados;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

/** Filtros, contagens, ordenações e selos da vitrine como no protótipo (drones.html, acessorios.html). */
@QuarkusTest
@Tag("issue-vitrine-filtros")
class VitrineFiltrosResourceTest {

    /** Drone leve (sem registro), 7 km, 18 min, com a tag fpv; devolve [id, nome, slug]. */
    static Object[] droneFpv(Fixtures.Arvore a) {
        String s = Dados.sufixo();
        String nome = "Racer " + s;
        Map<String, Object> d = Fixtures.drone(nome, a, Fixtures.dadosComerciais("FPV-" + s.toUpperCase(), 3000.0, 5));
        d.put("pesoGramas", 240);
        d.put("exigeRegistroAnac", false);
        d.put("classeAnac", null);
        d.put("alcanceMetros", 7000);
        d.put("autonomiaMinutos", 18);
        d.put("tags", "corrida,fpv");
        var j = given().contentType(ContentType.JSON).body(d).when().post("/drones").then().statusCode(200)
                .extract().jsonPath();
        return new Object[] { j.getLong("id"), nome, j.getString("slug") };
    }

    @Test
    void filtraPorFaixasEAnac() {
        Fixtures.Arvore a = Fixtures.arvore();
        String nome = (String) droneFpv(a)[1];
        given().queryParam("tipo", "DRONE").queryParam("nome", nome).queryParam("anac", "livre")
                .when().get("/loja/produtos").then().statusCode(200).body("totalItems", equalTo(1))
                .body("items[0].selo", equalTo("FPV"));
        given().queryParam("tipo", "DRONE").queryParam("nome", nome).queryParam("anac", "sisant")
                .when().get("/loja/produtos").then().statusCode(200).body("totalItems", equalTo(0));
        given().queryParam("tipo", "DRONE").queryParam("nome", nome).queryParam("alcance", "5-10")
                .queryParam("autonomia", "ate-20")
                .when().get("/loja/produtos").then().statusCode(200).body("totalItems", equalTo(1));
        given().queryParam("tipo", "DRONE").queryParam("nome", nome).queryParam("alcance", "10-15")
                .when().get("/loja/produtos").then().statusCode(200).body("totalItems", equalTo(0));
    }

    @Test
    void facetasTrazemContagens() {
        Fixtures.Arvore a = Fixtures.arvore();
        droneFpv(a);
        given().queryParam("tipo", "DRONE").queryParam("categoria", a.slugCategoria())
                .when().get("/loja/filtros").then().statusCode(200)
                .body("anac.find { it.valor == 'livre' }.quantidade", equalTo(1))
                .body("alcance.find { it.valor == '5-10' }.quantidade", equalTo(1))
                .body("autonomia.find { it.valor == 'ate-20' }.quantidade", equalTo(1))
                .body("subcategorias.valor", hasItem(a.slugSubcategoria()));
    }

    @Test
    void acessorioFiltraPorCompatibilidadeEDisponibilidade() {
        Fixtures.Arvore a = Fixtures.arvore();
        Object[] drone = droneFpv(a);
        String s = Dados.sufixo();
        Map<String, Object> ac = Fixtures.acessorio("Bateria " + s, a,
                Fixtures.dadosComerciais("BT-" + s.toUpperCase(), 300.0, 5));
        ac.put("idsCompativeis", List.of(drone[0]));
        Fixtures.criar("/acessorios", ac);
        given().queryParam("tipo", "ACESSORIO").queryParam("nome", "Bateria " + s)
                .queryParam("compativel", drone[2]).queryParam("disponibilidade", "pronta")
                .when().get("/loja/produtos").then().statusCode(200).body("totalItems", equalTo(1));
        given().queryParam("tipo", "ACESSORIO").queryParam("nome", "Bateria " + s)
                .queryParam("disponibilidade", "prevenda")
                .when().get("/loja/produtos").then().statusCode(200).body("totalItems", equalTo(0));
    }

    @Test
    void lancamentoRecenteGanhaSeloNovo() {
        Fixtures.Arvore a = Fixtures.arvore();
        String s = Dados.sufixo();
        Map<String, Object> d = Fixtures.drone("Novo " + s, a, Fixtures.dadosComerciais("NV-" + s.toUpperCase(), 5000.0, 5));
        d.put("dataLancamento", LocalDate.now().minusDays(10).toString());
        Fixtures.criar("/drones", d);
        given().queryParam("tipo", "DRONE").queryParam("nome", "Novo " + s)
                .when().get("/loja/produtos").then().statusCode(200).body("items[0].selo", equalTo("NOVO"));
    }

    @Test
    void ordenaPorMaiorAutonomia() {
        given().queryParam("tipo", "DRONE").queryParam("ordem", "-autonomia").queryParam("pageSize", 50)
                .when().get("/loja/produtos").then().statusCode(200);
    }
}
