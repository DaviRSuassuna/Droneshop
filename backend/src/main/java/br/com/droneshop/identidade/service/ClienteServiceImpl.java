package br.com.droneshop.identidade.service;

import java.time.LocalDateTime;

import br.com.droneshop.exception.ValidationException;
import br.com.droneshop.identidade.dto.ContaRequestDTO;
import br.com.droneshop.identidade.dto.PerfilRequestDTO;
import br.com.droneshop.identidade.dto.SenhaRequestDTO;
import br.com.droneshop.identidade.model.PerfilCliente;
import br.com.droneshop.identidade.model.PerfilPiloto;
import br.com.droneshop.identidade.model.TipoPessoa;
import br.com.droneshop.identidade.model.Usuario;
import br.com.droneshop.identidade.repository.PerfilClienteRepository;
import br.com.droneshop.identidade.repository.UsuarioRepository;
import br.com.droneshop.util.Documentos;
import br.com.droneshop.util.Textos;
import br.com.droneshop.identidade.client.KeycloakClient;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ForbiddenException;

@ApplicationScoped
public class ClienteServiceImpl implements ClienteService {

    @Inject
    KeycloakClient keycloak;

    @Inject
    LgpdService lgpd;

    @Inject
    UsuarioRepository usuarios;

    @Inject
    PerfilClienteRepository perfis;

    @Override
    @Transactional
    public PerfilCliente criarConta(ContaRequestDTO dto) {
        String documento = Documentos.somenteDigitos(Textos.nuloSeVazio(dto.documento()));
        TipoPessoa tipo = TipoPessoa.PF;
        if (documento != null) {
            tipo = TipoPessoa.valueOf(dto.idTipoPessoa());
            if (tipo == null)
                throw ValidationException.of("idTipoPessoa", "Tipo de pessoa não encontrado (back)");
            boolean valido = tipo == TipoPessoa.PF ? Documentos.cpfValido(documento) : Documentos.cnpjValido(documento);
            if (!valido)
                throw ValidationException.of("documento", (tipo == TipoPessoa.PF ? "CPF" : "CNPJ") + " inválido (back)");
            perfis.bloquearDocumento(documento);
            if (perfis.documentoEmUso(documento))
                throw ValidationException.of("documento", "Já existe uma conta com esse documento (back)");
        }
        if (usuarios.porEmail(dto.email()) != null)
            throw ValidationException.of("email", "Já existe uma conta com esse e-mail.");
        lgpd.conferirObrigatorios(dto.consentimentos());

        Usuario usuario = new Usuario();
        usuario.setNome(dto.nome().trim());
        usuario.setEmail(dto.email());
        String sub = keycloak.criar(usuario.getNome(), dto.email(), dto.senha(), true, false, "CLIENTE");
        usuario.setKeycloakSub(sub);
        usuario.setAtivo(true);
        usuarios.persist(usuario);

        PerfilCliente perfil = new PerfilCliente();
        perfil.setUsuario(usuario);
        perfil.setTipoPessoa(tipo);
        perfil.setNome(dto.nome().trim());
        perfil.setDocumento(documento);
        perfil.setTelefone(Documentos.somenteDigitosOuNulo(dto.telefone()));
        perfis.persist(perfil);
        usuario.setPerfilCliente(perfil);
        lgpd.registrar(usuario, dto.consentimentos());
        usuarios.flush();
        keycloak.enviarAcao(sub, "VERIFY_EMAIL");
        return perfil;
    }

    @Override
    public PerfilCliente perfilDoUsuario(Long idUsuario) {
        PerfilCliente perfil = perfis.porUsuario(idUsuario);
        if (perfil == null)
            throw new ForbiddenException("Usuário sem perfil de cliente.");
        return perfil;
    }

    @Override
    @Transactional
    public void alterarPerfil(Long idUsuario, PerfilRequestDTO dto) {
        PerfilCliente perfil = perfilDoUsuario(idUsuario);
        perfil.setNome(dto.nome().trim());
        perfil.setTelefone(Documentos.somenteDigitosOuNulo(dto.telefone()));
        perfil.setDataNascimento(dto.dataNascimento());
        if (dto.idPerfilPiloto() != null && PerfilPiloto.valueOf(dto.idPerfilPiloto()) == null)
            throw ValidationException.of("idPerfilPiloto", "Perfil de piloto inválido (back)");
        perfil.setPerfilPiloto(PerfilPiloto.valueOf(dto.idPerfilPiloto()));
        Usuario usuario = perfil.getUsuario();
        usuario.setNome(dto.nome().trim());
        keycloak.atualizar(usuario.getKeycloakSub(), usuario.getNome(), usuario.getEmail(), usuario.isAtivo());
    }

    @Override
    @Transactional
    public void trocarSenha(Long idUsuario, SenhaRequestDTO dto) {
        Usuario usuario = perfilDoUsuario(idUsuario).getUsuario();
        if (!keycloak.confirmarSenha(usuario.getEmail(), dto.senhaAtual()))
            throw ValidationException.of("senhaAtual", "Senha atual incorreta.");
        keycloak.trocarSenha(usuario.getKeycloakSub(), dto.senhaNova());
        usuario.setSenhaAlteradaEm(LocalDateTime.now());
    }
}
