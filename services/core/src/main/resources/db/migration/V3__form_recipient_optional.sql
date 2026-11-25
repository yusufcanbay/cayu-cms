-- A form may be saved without a recipient: its answers may go to an endpoint only (webhook), or the address comes
-- later. A page with a form that has neither is not published (PageService). An agreed exception to "every column
-- filled in every row" (Yusuf, 25.11.2026): the address belongs to the form, a table of its own would only move it.
ALTER TABLE form ALTER COLUMN recipient_email DROP NOT NULL;
