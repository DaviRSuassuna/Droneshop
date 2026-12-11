package br.com.droneshop.pedido.client;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.rest.client.annotation.ClientHeaderParam;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

@RegisterRestClient(configKey = "frete")
@Path("/api/v2/me")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@ClientHeaderParam(name = "Authorization", value = "{autorizacao}")
@ClientHeaderParam(name = "User-Agent", value = "{userAgent}")
public interface EtiquetaFreteClient {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Endereco(String name, String phone, String email, String document,
            @JsonProperty("company_document") String companyDocument,
            @JsonProperty("state_register") String stateRegister, String address, String complement,
            String number, String district, String city, @JsonProperty("state_abbr") String stateAbbr,
            @JsonProperty("country_id") String countryId, @JsonProperty("postal_code") String postalCode) {
    }

    record Produto(String name, String quantity, @JsonProperty("unitary_value") String unitaryValue) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Tag(String tag, @JsonInclude(JsonInclude.Include.ALWAYS) String url) {
    }

    record Opcoes(@JsonProperty("insurance_value") BigDecimal insuranceValue, boolean receipt,
            @JsonProperty("own_hand") boolean ownHand, boolean reverse,
            @JsonProperty("non_commercial") boolean nonCommercial, List<Tag> tags) {
    }

    record Carrinho(int service, Endereco from, Endereco to, List<Produto> products,
            List<FreteClient.Pacote> volumes, Opcoes options) {
    }

    record Pedidos(List<UUID> orders) {
    }

    record Impressao(String mode, List<UUID> orders) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Remessa(UUID id, String status, String tracking) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Servico(Integer id) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Destino(@JsonProperty("postal_code") String postalCode) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ItemCarrinho(UUID id, String status, String tracking, Servico service, Destino to, List<Tag> tags) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PaginaCarrinho(@JsonProperty("last_page") int lastPage, List<ItemCarrinho> data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Compra(List<Remessa> orders) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Checkout(Compra purchase) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Etiqueta(String url) {
    }

    default String autorizacao() {
        return "Bearer " + ConfigProvider.getConfig().getValue("aeria.frete.token", String.class);
    }

    default String userAgent() {
        return ConfigProvider.getConfig().getValue("aeria.frete.user-agent", String.class);
    }

    @POST
    @Path("/cart")
    Remessa adicionar(Carrinho carrinho);

    @GET
    @Path("/cart")
    PaginaCarrinho listarCarrinho(@QueryParam("page") int pagina);

    @POST
    @Path("/shipment/checkout")
    Checkout comprar(Pedidos pedidos);

    @POST
    @Path("/shipment/generate")
    JsonNode gerar(Pedidos pedidos);

    @POST
    @Path("/shipment/print")
    Etiqueta imprimir(Impressao impressao);

    @GET
    @Path("/imprimir/pdf/{id}")
    List<String> imprimirPdf(@PathParam("id") UUID id);
}
