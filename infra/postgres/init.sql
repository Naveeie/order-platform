-- One database per service. Runs once, when the postgres volume is first created.
CREATE DATABASE auth_db;
CREATE DATABASE inventory_db;
CREATE DATABASE order_db;
