CREATE TABLE cart_lock (
                           id INTEGER PRIMARY KEY CHECK (id = 1)
);

INSERT INTO cart_lock (id)
VALUES (1);