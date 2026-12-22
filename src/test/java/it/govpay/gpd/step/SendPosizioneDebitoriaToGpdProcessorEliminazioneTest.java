package it.govpay.gpd.step;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

import it.govpay.gpd.client.v3.api.DebtPositionsApiInstallmentsAndPaymentOptionsManagerApi;
import it.govpay.gpd.client.v3.beans.PaymentOptionModelV3;
import it.govpay.gpd.client.v3.beans.PaymentPositionModelV3;
import it.govpay.gpd.entity.PosizioneDebitoriaGpdEntity;
import it.govpay.gpd.gde.service.GdeService;
import it.govpay.gpd.mapper.PosizioneDebitoriaGpdMapperImpl;
import it.govpay.gpd.repository.OpzionePagamentoGpdRepository;
import it.govpay.gpd.repository.PendenzaGpdRepository;
import it.govpay.gpd.repository.SingoloVersamentoGpdRepository;
import it.govpay.gpd.service.GpdApiService;
import tools.jackson.databind.ObjectMapper;

@DisplayName("Posizione v3 con tutte le opzioni disponibili scadute: eliminazione sul GPD")
class SendPosizioneDebitoriaToGpdProcessorEliminazioneTest {

	private PosizioneDebitoriaGpdMapperImpl mapper;
	private DebtPositionsApiInstallmentsAndPaymentOptionsManagerApi api;
	private GdeService gde;
	private SendPosizioneDebitoriaToGpdProcessor processor;

	@BeforeEach
	void setUp() {
		this.mapper = mock(PosizioneDebitoriaGpdMapperImpl.class);
		this.api = mock(DebtPositionsApiInstallmentsAndPaymentOptionsManagerApi.class);
		this.gde = mock(GdeService.class);
		GpdApiService gpdApiService = mock(GpdApiService.class);
		when(gpdApiService.getGpdApiV3(any())).thenReturn(this.api);
		this.processor = new SendPosizioneDebitoriaToGpdProcessor(this.mapper, gpdApiService, this.gde,
				mock(ObjectMapper.class), mock(OpzionePagamentoGpdRepository.class), mock(PendenzaGpdRepository.class),
				mock(SingoloVersamentoGpdRepository.class));
	}

	private static PosizioneDebitoriaGpdEntity posizione(long debitoriDaRitirare) {
		PosizioneDebitoriaGpdEntity posizione = new PosizioneDebitoriaGpdEntity();
		posizione.setId(1L);
		posizione.setCodApplicazione("A2A");
		posizione.setCodDominio("01234567890");
		posizione.setCodDocumento("DOC-1");
		posizione.setNumOpzioniAttivate(0L);
		posizione.setNumOpzioniDisponibili(1L);
		posizione.setNumDebitoriDaRitirare(debitoriDaRitirare);
		posizione.setDataUltimaComunicazioneAca(java.time.OffsetDateTime.now().minusDays(1));
		return posizione;
	}

	private static PaymentPositionModelV3 payload(int opzioni) {
		PaymentPositionModelV3 model = new PaymentPositionModelV3();
		model.setPaymentOption(opzioni == 0 ? List.of() : List.of(new PaymentOptionModelV3()));
		return model;
	}

	private void payloadAggiornamento(int opzioni) throws Exception {
		when(this.mapper.posizioneDebitoriaGpdToPaymentPositionModelV3(any())).thenReturn(payload(opzioni));
	}

	private void payloadRitiro(int opzioni) throws Exception {
		when(this.mapper.posizioneDebitoriaGpdToPaymentPositionModelV3PerAnnullamento(any())).thenReturn(payload(opzioni));
	}

	private void tutteScadute(boolean valore) {
		when(this.mapper.tutteLeOpzioniDisponibiliScadute(any())).thenReturn(valore);
	}

	private void deleteRisponde(Object esito) throws Exception {
		if (esito instanceof RuntimeException e) {
			when(this.api.deletePositionWithHttpInfo(any(), any(), any())).thenThrow(e);
		} else {
			when(this.api.deletePositionWithHttpInfo(any(), any(), any())).thenReturn(ResponseEntity.ok("deleted"));
		}
	}

	private void updateRisponde(RuntimeException errore) throws Exception {
		if (errore != null) {
			when(this.api.updatePositionWithHttpInfo(any(), any(), any(), any(), any())).thenThrow(errore);
		} else {
			when(this.api.updatePositionWithHttpInfo(any(), any(), any(), any(), any())).thenReturn(ResponseEntity.ok(new PaymentPositionModelV3()));
		}
	}

	private void verificaNessunUpdateSulGpd() throws Exception {
		verify(this.api, never()).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
	}

	@Test
	@DisplayName("Aggiornamento, DELETE 200: la posizione e' eliminata, marcatura avanzata, nessun evento KO di aggiornamento")
	void aggiornamentoDelete200() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(0);
		payloadAggiornamento(0);
		tutteScadute(true);
		deleteRisponde(null);

		assertSame(item, this.processor.process(item));

		verify(this.api, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verificaNessunUpdateSulGpd();
		verify(this.gde, times(1)).salvaDeletePositionOk(any(), any(), any(), any(), any());
		verify(this.gde, never()).salvaUpdatePositionKo(any(PaymentPositionModelV3.class), any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
	}

	@Test
	@DisplayName("Aggiornamento, DELETE 404: nessun invio necessario, marcatura avanzata")
	void aggiornamentoDelete404() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(0);
		payloadAggiornamento(0);
		tutteScadute(true);
		deleteRisponde(new HttpClientErrorException(HttpStatus.NOT_FOUND));

		assertNotNull(this.processor.process(item));

		verify(this.api, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verificaNessunUpdateSulGpd();
	}

	@Test
	@DisplayName("Aggiornamento, DELETE 409: rinviata, marcatura non avanzata")
	void aggiornamentoDelete409() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(0);
		payloadAggiornamento(0);
		tutteScadute(true);
		deleteRisponde(new HttpClientErrorException(HttpStatus.CONFLICT));

		assertNull(this.processor.process(item));
		verificaNessunUpdateSulGpd();
	}

	@Test
	@DisplayName("Aggiornamento, DELETE 500: rinviata, marcatura non avanzata")
	void aggiornamentoDelete500() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(0);
		payloadAggiornamento(0);
		tutteScadute(true);
		deleteRisponde(new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));

		assertNull(this.processor.process(item));
		verificaNessunUpdateSulGpd();
	}

	@Test
	@DisplayName("Aggiornamento con payload vuoto non per sola scadenza: scarto definitivo, nessuna chiamata al GPD")
	void aggiornamentoIncongruenteNessunaChiamata() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(0);
		payloadAggiornamento(0);
		tutteScadute(false);

		assertSame(item, this.processor.process(item));

		verify(this.api, never()).deletePositionWithHttpInfo(any(), any(), any());
		verificaNessunUpdateSulGpd();
		verify(this.gde, times(1)).salvaUpdatePositionKo(any(PaymentPositionModelV3.class), any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
	}

	@Test
	@DisplayName("Rimozione debitore, il ritiro e' una DELETE 200: nessun aggiornamento successivo, una sola DELETE")
	void rimozioneRitiroDelete200() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(1);
		payloadRitiro(0);
		deleteRisponde(null);

		assertSame(item, this.processor.process(item));

		verify(this.api, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verificaNessunUpdateSulGpd();
		verify(this.mapper, never()).tutteLeOpzioniDisponibiliScadute(any());
	}

	@Test
	@DisplayName("Rimozione debitore, il ritiro e' una DELETE 404: nessun aggiornamento successivo, una sola DELETE")
	void rimozioneRitiroDelete404() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(1);
		payloadRitiro(0);
		deleteRisponde(new HttpClientErrorException(HttpStatus.NOT_FOUND));

		assertSame(item, this.processor.process(item));

		verify(this.api, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verificaNessunUpdateSulGpd();
	}

	@Test
	@DisplayName("Rimozione debitore, il ritiro e' una DELETE rifiutata: rinviata, nessun aggiornamento successivo")
	void rimozioneRitiroDeleteFallita() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(1);
		payloadRitiro(0);
		deleteRisponde(new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));

		assertNull(this.processor.process(item));

		verify(this.api, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verificaNessunUpdateSulGpd();
	}

	@Test
	@DisplayName("Rimozione debitore, ritiro in DRAFT 200 e opzioni disponibili inviabili: aggiornamento, nessuna DELETE")
	void rimozioneRitiroDraftEAggiornamento() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(1);
		payloadRitiro(1);
		payloadAggiornamento(1);
		updateRisponde(null);

		assertSame(item, this.processor.process(item));

		verify(this.api, times(2)).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
		verify(this.api, never()).deletePositionWithHttpInfo(any(), any(), any());
	}

	@Test
	@DisplayName("Rimozione debitore, ritiro in DRAFT 200 e opzioni disponibili scadute: una DRAFT e una DELETE")
	void rimozioneRitiroDraftEDelete() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(1);
		payloadRitiro(1);
		payloadAggiornamento(0);
		tutteScadute(true);
		updateRisponde(null);
		deleteRisponde(null);

		assertSame(item, this.processor.process(item));

		verify(this.api, times(1)).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
		verify(this.api, times(1)).deletePositionWithHttpInfo(any(), any(), any());
	}

	@Test
	@DisplayName("Rimozione debitore, ritiro in DRAFT con errore transitorio: rinviata, nessuna DELETE")
	void rimozioneRitiroDraftFallito() throws Exception {
		PosizioneDebitoriaGpdEntity item = posizione(1);
		payloadRitiro(1);
		updateRisponde(new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));

		assertNull(this.processor.process(item));

		verify(this.api, times(1)).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
		verify(this.api, never()).deletePositionWithHttpInfo(any(), any(), any());
	}
}
