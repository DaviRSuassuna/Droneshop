package br.com.droneshop.identidade.repository;

import br.com.droneshop.identidade.model.PerfilCliente;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class PerfilClienteRepository implements PanacheRepository<PerfilCliente> {

    public PerfilCliente porUsuario(Long idUsuario) {
        return find("usuario.id", idUsuario).firstResult();
    }

    public boolean documentoEmUso(String documento) {
        return count("documento", documento) > 0;
    }

    public void bloquearDocumento(String documento) {
        getEntityManager().createNativeQuery("SELECT 1 FROM pg_advisory_xact_lock(:documento)")
                .setParameter("documento", Long.parseLong(documento))
                .getSingleResult();
    }
}
