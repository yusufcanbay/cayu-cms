-- The consent to the privacy policy becomes a field of the form (type "consent", id "consent") instead of a fixed checkbox the form block
-- drew below the fields: every form gets it as the last field of its last step (the older shape {"fields": [...]} at the end of its fields),
-- so the website asks for it as before. Forms that have it already are left as they are.
UPDATE form
SET definition = CASE
        WHEN definition ? 'steps' THEN jsonb_set(definition,
                ARRAY['steps', (jsonb_array_length(definition -> 'steps') - 1)::text, 'fields'],
                (definition -> 'steps' -> -1 -> 'fields') || '{"id": "consent", "type": "consent", "required": true}'::jsonb)
        ELSE jsonb_set(definition, '{fields}', (definition -> 'fields') || '{"id": "consent", "type": "consent", "required": true}'::jsonb)
    END
WHERE NOT jsonb_path_exists(definition, '$.**.fields[*] ? (@.type == "consent")');
