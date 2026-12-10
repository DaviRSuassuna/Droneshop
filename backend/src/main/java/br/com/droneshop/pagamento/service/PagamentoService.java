package br.com.droneshop.pagamento.service;

import java.util.List;

import br.com.droneshop.pagamento.dto.PagamentoCheckoutRequestDTO;
import br.com.droneshop.pagamento.dto.PagamentoCheckoutResponseDTO;
import br.com.droneshop.pagamento.model.Pagamento;

public interface PagamentoService {

    PagamentoCheckoutResponseDTO checkout(Long idUsuario, Long idPedido, PagamentoCheckoutRequestDTO dto,
            String ipCliente);

    Pagamento simularPix(Long idUsuario, Long idPedido);

    Pagamento sincronizar(Long idUsuario, Long idPedido, String idPagamentoGateway);

    /** Consulta o gateway e aplica o status; repetir não duplica nada. */
    void webhook(String gatewayTransacaoId);

    List<Pagamento> doPedido(Long idPedido);

    Pagamento buscar(Long id);
}
