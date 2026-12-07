-- Roles as a table of their own, a person ↔ role many to many (ticket #2): the roles are fixed by CaYu (not made in the admin), a person
-- has ADMIN or EDITOR and the owner (the one who set CaYu up) OWNER as well. Later an assignment can be limited to an area (#34).
CREATE TABLE role (
    name VARCHAR(10) PRIMARY KEY
);
INSERT INTO role (name) VALUES ('ADMIN'), ('EDITOR'), ('OWNER');

CREATE TABLE user_role (
    user_id UUID        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role    VARCHAR(10) NOT NULL REFERENCES role(name),
    PRIMARY KEY (user_id, role)
);
-- at most one owner (UserService keeps that there is one: it is handed over, never just taken away)
CREATE UNIQUE INDEX ux_user_role_one_owner ON user_role (role) WHERE role = 'OWNER';

-- the roles people have now
INSERT INTO user_role (user_id, role) SELECT id, role FROM app_user;

-- the owner: the admin who has been there longest (the one who set CaYu up) — on a website without admins nobody yet
INSERT INTO user_role (user_id, role)
SELECT id, 'OWNER' FROM app_user WHERE role = 'ADMIN' ORDER BY date_created NULLS LAST, id LIMIT 1;

ALTER TABLE app_user DROP COLUMN role;
