package br.com.droneshop.pedido.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import br.com.droneshop.pedido.client.PlugNotasClient;
import br.com.droneshop.pedido.model.NotaFiscal;
import br.com.droneshop.pedido.model.SituacaoNotaFiscal;
import br.com.droneshop.pedido.model.StatusPedido;
import br.com.droneshop.pedido.model.TipoOrigemNota;
import br.com.droneshop.pedido.repository.NotaFiscalRepository;
import br.com.droneshop.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;

@ApplicationScoped
public class ConsultaNotaFiscal {

    private static final Logger LOG = Logger.getLogger(ConsultaNotaFiscal.class);
    private static final DateTimeFormatter DATA_EMISSAO = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    @Inject
    NotaFiscalRepository notas;

    @Inject
    NotaFiscalExternaService externa;

    @Inject
    Event<PedidoEntregueMensagem> pedidoEntregue;

    @Inject
    @RestClient
    PlugNotasClient cliente;

    @Scheduled(every = "${aeria.nfe.consulta-intervalo}", identity = "consultar-nfe",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void consultar() {
        consultarAgora();
    }

    public int consultarAgora() {
        if (!externa.configurada())
            return 0;

        List<Long> ids = QuarkusTransaction.requiringNew().call(notas::idsEmProcessamento);
        int processados = 0;
        for (Long id : ids) {
            try {
                if (QuarkusTransaction.requiringNew().call(() -> consultarNota(id)))
                    processados++;
            } catch (RuntimeException erro) {
                LOG.warnf(erro, "Falha ao consultar a nota fiscal %d no PlugNotas.", id);
            }
        }
        return processados;
    }

    private boolean consultarNota(Long id) {
        NotaFiscal nota = notas.find("id", id).withLock(LockModeType.PESSIMISTIC_WRITE).firstResult();
        if (nota == null || nota.getSituacao() != SituacaoNotaFiscal.PROCESSANDO)
            return false;
        List<PlugNotasClient.Resumo> resumos = cliente.consultar(nota.getIdExterno());
        if (resumos == null || resumos.isEmpty() || resumos.getFirst() == null)
            return false;

        PlugNotasClient.Resumo resumo = resumos.getFirst();
        switch (resumo.status()) {
            case "CONCLUIDO" -> {
                String chave = Textos.nuloSeVazio(resumo.chave());
                if (Textos.nuloSeVazio(resumo.numero()) == null || chave == null || chave.length() != 44
                        || Textos.nuloSeVazio(resumo.emissao()) == null)
                    throw new IllegalStateException("O PlugNotas retornou uma nota autorizada com dados incompletos.");
                nota.setDataEmissao(LocalDate.parse(resumo.emissao(), DATA_EMISSAO).atStartOfDay());
                nota.setNumero(resumo.numero());
                // O sandbox não devolve "serie" no resumo; a série são os dígitos 23 a 25 da chave de acesso
                nota.setSerie(Textos.nuloSeVazio(resumo.serie()) != null ? resumo.serie() : chave.substring(22, 25));
                nota.setChaveAcesso(resumo.chave());
                nota.setSituacao(SituacaoNotaFiscal.AUTORIZADA);
                if (nota.getTipoOrigem() == TipoOrigemNota.VENDA && nota.getPedido().getStatus() == StatusPedido.ENTREGUE)
                    pedidoEntregue.fire(new PedidoEntregueMensagem(nota.getPedido().getId()));
                return true;
            }
            case "REJEITADO", "DENEGADO" -> {
                nota.setSituacao(SituacaoNotaFiscal.REJEITADA);
                LOG.warnf("Nota fiscal %d rejeitada pelo PlugNotas: %s", id, resumo.mensagem());
                return true;
            }
            case null, default -> {
                return false;
            }
        }
    }
}
