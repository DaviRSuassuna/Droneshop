package br.com.droneshop.pagamento.client;

import java.math.BigDecimal;
import java.util.List;

import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.rest.client.annotation.ClientHeaderParam;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

// Mercado Pago em sandbox (D2). URL em quarkus.rest-client.mercadopago.url, token em aeria.mercadopago.token;
// nos testes aponta para o MercadoPagoFalso (D34).
@RegisterRestClient(configKey = "mercadopago")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@ClientHeaderParam(name = "Authorization", value = "{autorizacao}", required = false)
public interface MercadoPagoClient {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record NovoPagamento(@JsonProperty("transaction_amount") BigDecimal transactionAmount,
            @JsonProperty("payment_method_id") String paymentMethodId, String token,
            @JsonProperty("issuer_id") String issuerId, Integer installments,
            @JsonProperty("external_reference") String externalReference, String description, Pagador payer) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PagamentoGateway(String id, String status,
            @JsonProperty("external_reference") String externalReference,
            @JsonProperty("status_detail") String statusDetail,
            @JsonProperty("point_of_interaction") Interacao pointOfInteraction,
            @JsonProperty("transaction_details") DetalhesTransacao transactionDetails, CodigoBarras barcode) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Interacao(@JsonProperty("transaction_data") DadosTransacao transactionData) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record DadosTransacao(@JsonProperty("qr_code") String qrCode,
            @JsonProperty("qr_code_base64") String qrCodeBase64, @JsonProperty("ticket_url") String ticketUrl) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record DetalhesTransacao(@JsonProperty("external_resource_url") String externalResourceUrl) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CodigoBarras(String content) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Pagador(String email, Identificacao identification, @JsonProperty("first_name") String firstName,
            @JsonProperty("last_name") String lastName, EnderecoPagador address) {
    }

    record Identificacao(String type, String number) {
    }

    record EnderecoPagador(@JsonProperty("zip_code") String zipCode,
            @JsonProperty("street_name") String streetName, @JsonProperty("street_number") String streetNumber,
            String neighborhood, String city, @JsonProperty("federal_unit") String federalUnit) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MetodoGateway(String id, @JsonProperty("payment_type_id") String paymentTypeId) {
    }

    record NovoEstorno(BigDecimal amount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record EstornoGateway(String id, String status) {
    }

    /** Bearer do aeria.mercadopago.token; sem token (testes) o header não vai. */
    default String autorizacao() {
        String t = ConfigProvider.getConfig().getOptionalValue("aeria.mercadopago.token", String.class).orElse("");
        return t.isBlank() ? null : "Bearer " + t;
    }

    @GET
    @Path("/v1/payment_methods")
    List<MetodoGateway> listarMetodos();

    @POST
    @Path("/v1/payments")
    PagamentoGateway criar(@HeaderParam("X-Idempotency-Key") String chave, NovoPagamento pagamento);

    @GET
    @Path("/v1/payments/{id}")
    PagamentoGateway consultar(@PathParam("id") String id);

    @POST
    @Path("/v1/payments/{id}/refunds")
    EstornoGateway estornar(@PathParam("id") String id, NovoEstorno estorno);
}
