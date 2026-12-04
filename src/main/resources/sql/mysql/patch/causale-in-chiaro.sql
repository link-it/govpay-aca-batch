-- Causale del versamento in chiaro (link-it/govpay-aca-batch#84, link-it/govpay#929).
-- Da eseguire nell'aggiornamento a GovPay 3.10.0, a batch fermo, dopo la patch 3.10.0
-- del core. Richiede MySQL 8.0 o MariaDB 10.0.5 (REGEXP_REPLACE).
-- Toglie la decodifica base64 della causale da v_versamenti_gpd modificando solo quella
-- espressione nella definizione installata: colonne, join e filtri aggiunti
-- dall'installazione restano. CREATE OR REPLACE VIEW imposta come DEFINER l'utente che
-- esegue lo script. Se la vista non esiste o non contiene la decodifica, non la
-- modifica: lo script si puo' rieseguire.
SET @definizione = (SELECT VIEW_DEFINITION FROM information_schema.VIEWS
                     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'v_versamenti_gpd');
SET @nuova = REGEXP_REPLACE(@definizione,
    '(?i)cast\\(from_base64\\(.*?\\)\\s+as\\s+`?causale_versamento`?',
    '`versamenti`.`causale_versamento` AS `causale_versamento`');
SET @esito = CASE WHEN @definizione IS NULL THEN 'v_versamenti_gpd assente: nessuna modifica'
                  WHEN @nuova = @definizione THEN 'v_versamenti_gpd senza decodifica della causale: nessuna modifica'
                  ELSE 'v_versamenti_gpd aggiornata: causale letta senza decodifica' END;
SET @istruzione = CASE WHEN @definizione IS NULL OR @nuova = @definizione THEN 'DO 0'
                       ELSE CONCAT('CREATE OR REPLACE VIEW v_versamenti_gpd AS ', @nuova) END;
PREPARE istruzione FROM @istruzione;
EXECUTE istruzione;
DEALLOCATE PREPARE istruzione;
SELECT @esito AS esito;
