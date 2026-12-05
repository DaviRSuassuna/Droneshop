package br.com.droneshop.catalogo;

import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Dados;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;

/** "Quem levou também comprou" no carrinho e "% vendido" na oferta relâmpago (protótipo). */
@QuarkusTest
@Tag("issue-vitrine-filtros")
class RecomendacoesOfertasResourceTest {

    @Test
    void recomendaAcessorioCompativelSemRepetirOItemDoCarrinho() {
        Fixtures.Arvore a = Fixtures.arvore();
        Fixtures.ProdutoCriado drone = Fixtures.criarDrone(a, 5000.0, 5);
        String s = Dados.sufixo();
        Map<String, Object> ac = Fixtures.acessorio("Bateria " + s, a,
                Fixtures.dadosComerciais("RB-" + s.toUpperCase(), 400.0, 5));
        ac.put("idsCompativeis", List.of(drone.id()));
        long idAcessorio = Fixtures.criar("/acessorios", ac);
        given().queryParam("produtos", drone.id()).queryParam("limite", 12)
                .when().get("/loja/recomendacoes").then().statusCode(200)
                .body("id", hasItem((int) idAcessorio))
                .body("id", not(hasItem((int) drone.id())));
    }

    @Test
    void semProdutosNaoRecomendaNada() {
        given().when().get("/loja/recomendacoes").then().statusCode(200).body("size()", equalTo(0));
    }

    @Test
    void ofertaTrazVendidasEDisponivel() {
        Fixtures.ProdutoCriado p = Fixtures.criarAcessorio(1000.0, 7);
        Map<String, Object> promo = new HashMap<>();
        promo.put("nome", "Relâmpago " + Dados.sufixo());
        promo.put("idEscopo", 1);
        promo.put("dataInicio", LocalDateTime.now().minusDays(1).truncatedTo(ChronoUnit.SECONDS).toString());
        promo.put("dataFim", LocalDateTime.now().plusDays(5).truncatedTo(ChronoUnit.SECONDS).toString());
        promo.put("percentualDesconto", 10);
        promo.put("ativa", true);
        promo.put("idsProdutos", List.of(p.id()));
        Fixtures.criar("/promocoes", promo);
        given().when().get("/loja/ofertas").then().statusCode(200)
                .body("find { it.produto.id == " + p.id() + " }.vendidas", equalTo(0))
                .body("find { it.produto.id == " + p.id() + " }.disponivel", equalTo(7));
    }
}
