package br.com.droneshop.pedido.client;

import java.util.Optional;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "aeria.remetente")
public interface RemetenteConfig {

    Optional<String> nome();
    Optional<String> cnpj();
    Optional<String> telefone();
    Optional<String> email();
    Optional<String> endereco();
    Optional<String> numero();
    Optional<String> complemento();
    Optional<String> bairro();
    Optional<String> cidade();
    Optional<String> uf();
    Optional<String> cep();
}
