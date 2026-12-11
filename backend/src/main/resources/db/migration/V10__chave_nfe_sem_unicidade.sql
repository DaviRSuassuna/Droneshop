-- O sandbox do PlugNotas devolve sempre o mesmo número de nota, repetindo a chave de acesso;
-- a unicidade da chave real é garantida pela SEFAZ, e a nota simulada gera chaves distintas.
ALTER TABLE nota_fiscal DROP CONSTRAINT IF EXISTS nota_fiscal_chave_acesso_key;
