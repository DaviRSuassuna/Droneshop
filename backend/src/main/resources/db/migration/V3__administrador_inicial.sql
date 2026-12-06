-- Administrador inicial: o login e a senha ficam no Keycloak (D56), usuário admin@aeria.com.br
-- com id aeria-admin no realm de produção. Aqui só o vínculo pelo sub e o papel ADMIN (id 1).
insert into usuario (nome, email, keycloak_sub, ativo)
select 'Administrador', 'admin@aeria.com.br', 'aeria-admin', true
where not exists (select 1 from usuario where keycloak_sub = 'aeria-admin');

insert into perfil_administrativo (papel, usuario_id)
select 1, u.id from usuario u
where u.keycloak_sub = 'aeria-admin'
  and not exists (select 1 from perfil_administrativo p where p.usuario_id = u.id);
