package br.com.droneshop.catalogo;

import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.compra.CupomResourceTest;
import br.com.droneshop.testes.Dados;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

/** Opções do protótipo em promocao-nova e cupom-novo: selo, Ofertas, capa e cupom na página Ofertas. */
@QuarkusTest
@Tag("issue-opcoes-promocao-cupom")
class OpcoesPromocaoCupomResourceTest {

    @Test
    void promocaoComSeloEForaDasOfertas() {
        Object[] drone = VitrineFiltrosResourceTest.droneFpv(Fixtures.arvore());
        long id = (Long) drone[0];
        Map<String, Object> p = PromocaoResourceTest.promocao(id, -1, 5);
        p.put("exibirEmOfertas", false);
        p.put("destaqueHome", true);
        PromocaoResourceTest.post(p).statusCode(200)
                .body("exibirEmOfertas", equalTo(false)).body("seloOferta", equalTo(true))
                .body("destaqueHome", equalTo(true)).body("encerrarSemEstoque", equalTo(false));
        given().queryParam("nome", drone[1]).when().get("/loja/produtos").then().statusCode(200)
                .body("items[0].selo", equalTo("OFERTA"));
        given().when().get("/loja/ofertas").then().statusCode(200)
                .body("produto.id", not(hasItem((int) id)));
        given().queryParam("tipo", "DRONE").queryParam("ordem", "home").when().get("/loja/produtos")
                .then().statusCode(200).body("items[0].id", equalTo((int) id));
    }

    @Test
    void cupomMarcadoApareceNasOfertas() {
        String codigo = "OFE" + Dados.sufixo().toUpperCase();
        Map<String, Object> c = CupomResourceTest.cupom(codigo, 1, 10);
        c.put("exibirEmOfertas", true);
        c.put("primeiroPedido", true);
        CupomResourceTest.post(c).statusCode(200).body("primeiroPedido", equalTo(true))
                .body("acumulaComPromocoes", equalTo(true));
        given().when().get("/loja/cupons").then().statusCode(200).body("codigo", hasItem(codigo));
    }

    @Test
    void cupomSemOpcaoFicaForaDasOfertas() {
        String codigo = "SEM" + Dados.sufixo().toUpperCase();
        CupomResourceTest.post(CupomResourceTest.cupom(codigo, 1, 10)).statusCode(200);
        given().contentType(ContentType.JSON).when().get("/loja/cupons").then().statusCode(200)
                .body("codigo", not(hasItem(codigo)));
    }
}
