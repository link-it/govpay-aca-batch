-- Causale del versamento in chiaro (link-it/govpay-aca-batch#84, link-it/govpay#929).
-- Da eseguire nell'aggiornamento a GovPay 3.10.0, a batch fermo, dopo la patch 3.10.0
-- del core.
-- Toglie la decodifica base64 della causale da v_versamenti_gpd modificando solo quella
-- espressione nella definizione installata (ALTER VIEW): colonne, join, filtri e
-- permessi aggiunti dall'installazione restano. Se la vista non esiste o non contiene
-- la decodifica, non la modifica: lo script si puo' rieseguire.
DECLARE @definizione NVARCHAR(MAX) = OBJECT_DEFINITION(OBJECT_ID('v_versamenti_gpd'));
DECLARE @maiuscola NVARCHAR(MAX) = UPPER(@definizione);
DECLARE @inizio INT = CHARINDEX('CAST(N''''', @maiuscola);
DECLARE @fine INT;
IF @definizione IS NULL
    PRINT 'v_versamenti_gpd assente: nessuna modifica';
ELSE IF @inizio = 0 OR CHARINDEX('XS:BASE64BINARY', @maiuscola, @inizio) = 0
    PRINT 'v_versamenti_gpd senza decodifica della causale: nessuna modifica';
ELSE
BEGIN
    -- l'alias della colonna e' la prima occorrenza di causale_versamento dopo il tipo del risultato
    SET @fine = CHARINDEX('CAUSALE_VERSAMENTO', @maiuscola, CHARINDEX('VARBINARY(MAX)', @maiuscola, @inizio)) + LEN('causale_versamento');
    SET @definizione = STUFF(@definizione, @inizio, @fine - @inizio, 'versamenti.causale_versamento AS causale_versamento');
    SET @definizione = STUFF(@definizione, CHARINDEX('CREATE', UPPER(@definizione)), LEN('CREATE'), 'ALTER');
    EXEC sp_executesql @definizione;
    PRINT 'v_versamenti_gpd aggiornata: causale letta senza decodifica';
END;
