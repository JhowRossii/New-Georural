-- Dois bancos no mesmo Postgres. Keycloak e Airflow nao compartilham
-- nada entre si; separar em dois containers so gastaria memoria.
CREATE DATABASE keycloak OWNER georural;
CREATE DATABASE airflow  OWNER georural;