package it.govpay.gpd.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.test.JobOperatorTestUtils;
import org.springframework.batch.test.JobRepositoryTestUtils;
import org.springframework.batch.test.context.SpringBatchTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

import it.govpay.gpd.Application;
import it.govpay.gpd.client.v3.api.DebtPositionActionsApiApi;
import it.govpay.gpd.client.v3.api.DebtPositionsApiInstallmentsAndPaymentOptionsManagerApi;
import it.govpay.gpd.client.v3.beans.PaymentOptionModelV3;
import it.govpay.gpd.client.v3.beans.PaymentPositionModelResponseV3;
import it.govpay.gpd.client.v3.beans.PaymentPositionModelResponseV3.StatusEnum;
import it.govpay.gpd.client.v3.beans.PaymentPositionModelV3;
import it.govpay.gpd.entity.VersamentoGpdEntity.StatoVersamento;
import it.govpay.gpd.repository.DocumentoRepository;
import it.govpay.gpd.service.GpdApiService;
import it.govpay.gpd.test.entity.DocumentoFullEntity;
import it.govpay.gpd.test.entity.OpzionePagamentoFullEntity;
import it.govpay.gpd.test.entity.PdDebitoreFullEntity;
import it.govpay.gpd.test.entity.SingoloVersamentoFullEntity;
import it.govpay.gpd.test.entity.SingoloVersamentoFullEntity.StatoSingoloVersamento;
import it.govpay.gpd.test.entity.VersamentoFullEntity;
import it.govpay.gpd.test.repository.DocumentoFullRepository;
import it.govpay.gpd.test.repository.OpzionePagamentoFullRepository;
import it.govpay.gpd.test.repository.DebitoreFullRepository;
import it.govpay.gpd.test.repository.PdDebitoreFullRepository;
import it.govpay.gpd.test.utils.PaymentPositionModelV3Utils;
import it.govpay.gpd.test.utils.PosizioneDebitoriaUtils;
import it.govpay.gpd.test.utils.VersamentoUtils;
import it.govpay.gpd.test.costanti.Costanti;
import it.govpay.pendenze.model.StatoOpzionePagamento;
import it.govpay.pendenze.model.TipologiaOpzionePagamento;

/**
 * Verifica end-to-end dello step {@code spedizionePosizioneDebitoriaStep} (reader +
 * processor + writer, nello stesso job {@code gpdSenderJob} dello step legacy) sulla
 * tabella di decisione: caricamento, opzione ATTIVATA (skip), annullamento totale.
 */
@SpringBootTest(classes = Application.class)
@EnableAutoConfiguration
@DisplayName("Test Invio GPD - Posizioni debitorie v3")
@DirtiesContext(classMode = ClassMode.BEFORE_EACH_TEST_METHOD)
@ActiveProfiles("test")
@ExtendWith(MockitoExtension.class)
@SpringBatchTest
class UC_6_PosizioneDebitoriaTest extends UC_00_BaseTest {

	@MockitoBean
	GpdApiService gpdApiService;

	@Autowired
	private JobOperatorTestUtils jobOperatorTestUtils;

	@Autowired
	private JobRepositoryTestUtils jobRepositoryTestUtils;

	@Autowired
	@Qualifier(value = "gpdSenderJob")
	private Job job;

	@Autowired
	private DocumentoFullRepository documentoFullRepository;

	@Autowired
	private OpzionePagamentoFullRepository opzionePagamentoFullRepository;

	@Autowired
	private DebitoreFullRepository debitoreFullRepository;

	@Autowired
	private PdDebitoreFullRepository pdDebitoreFullRepository;

	@Autowired
	private DocumentoRepository documentoRepository;

	DebtPositionsApiInstallmentsAndPaymentOptionsManagerApi gpdApiV3;
	DebtPositionActionsApiApi gpdActionsApiV3;

	@BeforeEach
	void setUp() {
		MockitoAnnotations.openMocks(this);
		this.cleanDB();

		gpdApiV3 = mock(DebtPositionsApiInstallmentsAndPaymentOptionsManagerApi.class);
		gpdActionsApiV3 = mock(DebtPositionActionsApiApi.class);

		Mockito.lenient().when(gpdApiService.getGpdApiV3(any())).thenReturn(gpdApiV3);
		Mockito.lenient().when(gpdApiService.getGpdActionsApiV3(any())).thenReturn(gpdActionsApiV3);
		Mockito.lenient().when(gpdApiService.getGpdBasePathV3(any())).thenReturn("http://fakehost:8080/");

		jobOperatorTestUtils.setJob(job);
	}

	@AfterEach
	void tearDown() {
		jobRepositoryTestUtils.removeJobExecutions();
		this.cleanDB();
	}

	@Override
	public void cleanDB() {
		super.cleanDB();
		this.opzionePagamentoFullRepository.deleteAll();
		this.pdDebitoreFullRepository.deleteAll();
		this.debitoreFullRepository.deleteAll();
		this.documentoFullRepository.deleteAll();
	}

	@Test
	@DisplayName("Soluzione unica mai comunicata: createPosition, getPosition (VALID), nessuna publish")
	void UC_6_01_SoluzioneUnicaMaiComunicata_Create() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-001", null);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-001", 1, 10.00, StatoVersamento.NON_ESEGUITO);

		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseCreateOk);
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelResponseV3>>) invocation -> PaymentPositionModelV3Utils.creaResponseGetPositionOk(invocation, StatusEnum.VALID));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertNotNull(documentoAggiornato.getDataUltimaComunicazioneAca());

		VersamentoFullEntity rataAggiornata = versamentoFullRepository.findById(
				versamentoFullRepository.findFirstByOrderByIdDesc().getId()).orElseThrow();
		assertNotNull(rataAggiornata.getDataUltimaComunicazioneAca());

		verify(gpdActionsApiV3, never()).publishPositionWithHttpInfo(any(), any(), any());
	}

	@Test
	@DisplayName("Opzione ATTIVATA: nessun invio, solo marcatura come comunicata")
	void UC_6_02_OpzioneAttivata_Skip() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-002", null);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ATTIVATA);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-002", 1, 10.00, StatoVersamento.ESEGUITO);

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertNotNull(documentoAggiornato.getDataUltimaComunicazioneAca());

		verify(gpdApiService, never()).getGpdApiV3(any());
		verify(gpdApiService, never()).getGpdActionsApiV3(any());
	}

	@Test
	@DisplayName("Annullamento totale (tutte ANNULLATA, gia' comunicata): PUT toPublish=false")
	void UC_6_03_AnnullamentoTotale() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-003", comunicataIeri);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ANNULLATA);
		VersamentoFullEntity rata = PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-003", 1, 10.00, StatoVersamento.ANNULLATO);
		// come il vero writer v3 dopo un invio riuscito: marca anche la rata, non solo il
		// documento - deve restare distinguibile da una comunicazione legacy pre-migrazione
		// (qui avviene dopo la creazione dell'opzione, non prima, come nel caso legacy).
		rata.setDataUltimaComunicazioneAca(OffsetDateTime.now());
		versamentoFullRepository.save(rata);

		Mockito.lenient().when(gpdApiV3.updatePositionWithHttpInfo(any(), any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseUpdateOk);

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));

		verify(gpdApiV3).updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(false), any());
	}

	@Test
	@DisplayName("Aggiornamento con 404 (posizione mai creata sul GPD): recupero tramite creazione")
	void UC_6_04_Aggiornamento404_RecuperaConCreazione() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-004", comunicataIeri);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		VersamentoFullEntity rata = PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-004", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		// come il vero writer v3 dopo un invio riuscito: marca anche la rata, non solo il documento.
		rata.setDataUltimaComunicazioneAca(OffsetDateTime.now());
		versamentoFullRepository.save(rata);

		Mockito.lenient().when(gpdApiV3.updatePositionWithHttpInfo(any(), any(), any(), any(), any()))
				.thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND, "Not Found"));
		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseCreateOk);
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelResponseV3>>) invocation -> PaymentPositionModelV3Utils.creaResponseGetPositionOk(invocation, StatusEnum.VALID));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3).updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(true), any());
		verify(gpdApiV3).createPositionWithHttpInfo(any(), any(), any(), any());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));
	}

	@Test
	@DisplayName("Annullamento con 404 (nulla da ritirare): scarto definitivo, nessun recupero tramite creazione")
	void UC_6_05_Annullamento404_NessunRecupero() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-005", comunicataIeri);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ANNULLATA);
		VersamentoFullEntity rata = PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-005", 1, 10.00, StatoVersamento.ANNULLATO);
		// come il vero writer v3 dopo un invio riuscito: marca anche la rata, non solo il documento.
		rata.setDataUltimaComunicazioneAca(OffsetDateTime.now());
		versamentoFullRepository.save(rata);

		Mockito.lenient().when(gpdApiV3.updatePositionWithHttpInfo(any(), any(), any(), any(), any()))
				.thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND, "Not Found"));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3).updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(false), any());
		verify(gpdApiV3, never()).createPositionWithHttpInfo(any(), any(), any(), any());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));
	}

	@Test
	@DisplayName("Creazione con 409 seguito da lettura con 404: esito rinviato, nessuna marcatura come comunicata")
	void UC_6_06_Creazione409LetturaNonTrovata_Rinviata() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-006", null);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-006", 1, 10.00, StatoVersamento.NON_ESEGUITO);

		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenThrow(new HttpClientErrorException(HttpStatus.CONFLICT, "Conflict"));
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND, "Not Found"));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdActionsApiV3, never()).publishPositionWithHttpInfo(any(), any(), any());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertEquals(null, documentoAggiornato.getDataUltimaComunicazioneAca());
	}

	@Test
	@DisplayName("Creazione con 201 seguita da lettura di verifica fallita (404): esito rinviato, nessuna marcatura come comunicata")
	void UC_6_07_Creazione201LetturaFallita_Rinviata() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-007", null);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-007", 1, 10.00, StatoVersamento.NON_ESEGUITO);

		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseCreateOk);
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND, "Not Found"));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdActionsApiV3, never()).publishPositionWithHttpInfo(any(), any(), any());

		// la creazione e' confermata (201), ma la verifica fallisce: non si puo'
		// escludere che sia rimasta DRAFT, non va marcata come comunicata.
		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertEquals(null, documentoAggiornato.getDataUltimaComunicazioneAca());
	}

	@Test
	@DisplayName("Rata con causale propria: la installment usa la causale della rata, non la descrizione del documento")
	void UC_6_08_RataConCausalePropria_UsaCausaleRata() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-008", null);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		VersamentoFullEntity rata = PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-008", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		rata.setCausaleVersamento("Causale specifica della rata");
		versamentoFullRepository.save(rata);

		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseCreateOk);
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelResponseV3>>) invocation -> PaymentPositionModelV3Utils.creaResponseGetPositionOk(invocation, StatusEnum.VALID));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		ArgumentCaptor<PaymentPositionModelV3> modelCaptor = ArgumentCaptor.forClass(PaymentPositionModelV3.class);
		verify(gpdApiV3).createPositionWithHttpInfo(any(), modelCaptor.capture(), any(), any());

		assertEquals("Causale specifica della rata",
				modelCaptor.getValue().getPaymentOption().get(0).getInstallments().get(0).getDescription());
	}

	@Test
	@DisplayName("Posizione con due debitori: una opzione per debitore, ciascuna con il proprio debitore nel payload")
	void UC_6_09_DueDebitori_OgniOpzioneHaIlProprioDebitore() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-009", null);
		PdDebitoreFullEntity debitoreA = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 0, "RSSMRA80A01H501U", "Mario Rossi");
		PdDebitoreFullEntity debitoreB = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 1, "VRDLGI85B41F205Z", "Luigia Verdi");
		OpzionePagamentoFullEntity opzioneA = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreA.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		OpzionePagamentoFullEntity opzioneB = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreB.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzioneA.getId(), "DOC-009-A", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzioneB.getId(), "DOC-009-B", 1, 20.00, StatoVersamento.NON_ESEGUITO);

		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseCreateOk);
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelResponseV3>>) invocation -> PaymentPositionModelV3Utils.creaResponseGetPositionOk(invocation, StatusEnum.VALID));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		ArgumentCaptor<PaymentPositionModelV3> modelCaptor = ArgumentCaptor.forClass(PaymentPositionModelV3.class);
		verify(gpdApiV3).createPositionWithHttpInfo(any(), modelCaptor.capture(), any(), any());

		List<PaymentOptionModelV3> opzioni = modelCaptor.getValue().getPaymentOption();
		assertEquals(2, opzioni.size());
		assertEquals(Set.of("RSSMRA80A01H501U", "VRDLGI85B41F205Z"),
				opzioni.stream().map(o -> o.getDebtor().getFiscalCode()).collect(Collectors.toSet()));
		assertEquals(Set.of("Mario Rossi", "Luigia Verdi"),
				opzioni.stream().map(o -> o.getDebtor().getFullName()).collect(Collectors.toSet()));
	}

	@Test
	@DisplayName("Debitore rimosso dopo l'ultima comunicazione: la posizione va in DRAFT con tutte le opzioni e viene ripubblicata con le sole opzioni del debitore rimasto")
	void UC_6_10_DebitoreRimosso_RitiroERipubblicazione() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-010", comunicataIeri);
		PdDebitoreFullEntity debitoreA = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 0, "RSSMRA80A01H501U", "Mario Rossi");
		PdDebitoreFullEntity debitoreB = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 1, "VRDLGI85B41F205Z", "Luigia Verdi");
		debitoreB.setDataRimozione(OffsetDateTime.now());
		pdDebitoreFullRepository.save(debitoreB);

		OpzionePagamentoFullEntity opzioneA = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreA.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		OpzionePagamentoFullEntity opzioneB = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreB.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ANNULLATA);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzioneA.getId(), "DOC-010-A", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzioneB.getId(), "DOC-010-B", 1, 20.00, StatoVersamento.ANNULLATO);

		Mockito.lenient().when(gpdApiV3.updatePositionWithHttpInfo(any(), any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseUpdateOk);

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		ArgumentCaptor<PaymentPositionModelV3> modelCaptor = ArgumentCaptor.forClass(PaymentPositionModelV3.class);
		ArgumentCaptor<Boolean> toPublishCaptor = ArgumentCaptor.forClass(Boolean.class);
		verify(gpdApiV3, times(2)).updatePositionWithHttpInfo(any(), any(), modelCaptor.capture(), toPublishCaptor.capture(), any());

		// prima il ritiro (DRAFT) con il payload completo, poi la ripubblicazione
		assertEquals(List.of(Boolean.FALSE, Boolean.TRUE), toPublishCaptor.getAllValues());
		assertEquals(2, modelCaptor.getAllValues().get(0).getPaymentOption().size());
		List<PaymentOptionModelV3> opzioniRipubblicate = modelCaptor.getAllValues().get(1).getPaymentOption();
		assertEquals(1, opzioniRipubblicate.size());
		assertEquals("RSSMRA80A01H501U", opzioniRipubblicate.get(0).getDebtor().getFiscalCode());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));
	}

	@Test
	@DisplayName("Debitore rimosso gia' comunicato a GPD: nessun ritiro, un normale aggiornamento")
	void UC_6_11_DebitoreRimossoGiaComunicato_SoloAggiornamento() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-011", comunicataIeri);
		PdDebitoreFullEntity debitoreA = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 0, "RSSMRA80A01H501U", "Mario Rossi");
		PdDebitoreFullEntity debitoreB = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 1, "VRDLGI85B41F205Z", "Luigia Verdi");
		// rimosso e comunicato in un giro precedente: la rimozione non e' piu' da comunicare
		debitoreB.setDataRimozione(OffsetDateTime.now().minusDays(2));
		pdDebitoreFullRepository.save(debitoreB);

		OpzionePagamentoFullEntity opzioneA = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreA.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		OpzionePagamentoFullEntity opzioneB = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreB.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ANNULLATA);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzioneA.getId(), "DOC-011-A", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzioneB.getId(), "DOC-011-B", 1, 20.00, StatoVersamento.ANNULLATO);

		Mockito.lenient().when(gpdApiV3.updatePositionWithHttpInfo(any(), any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseUpdateOk);

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, times(1)).updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(true), any());
		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(false), any());
	}

	@Test
	@DisplayName("Data di pubblicazione futura: la posizione non viene inviata finche' la data di ultima modifica non e' raggiunta")
	void UC_6_12_DataPubblicazioneFutura_NonInviata() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-012", null);
		// la libreria posticipa la data di ultima modifica a quella di pubblicazione
		documento.setDataUltimaModificaAca(OffsetDateTime.now().plusDays(2));
		documentoFullRepository.save(documento);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-012", 1, 10.00, StatoVersamento.NON_ESEGUITO);

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiService, never()).getGpdApiV3(any());
		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertEquals(null, documentoAggiornato.getDataUltimaComunicazioneAca());
	}

	@Test
	@DisplayName("Pubblicazione futura con marcatura ACA precedente (dato migrato): la posizione non viene inviata")
	void UC_6_13_PubblicazioneFuturaConMarcaturaPrecedente_NonInviata() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-013", null);
		// la marcatura ACA e' gia' nel passato (come dopo la migrazione dei dati): conta la data
		documento.setDataUltimaModificaAca(OffsetDateTime.now().minusHours(1));
		documento.setDataPubblicazione(LocalDateTime.now().plusDays(2));
		documentoFullRepository.save(documento);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-013", 1, 10.00, StatoVersamento.NON_ESEGUITO);

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiService, never()).getGpdApiV3(any());
		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertEquals(null, documentoAggiornato.getDataUltimaComunicazioneAca());
	}

	@Test
	@DisplayName("Pubblicazione raggiunta: la posizione viene inviata senza validityDate")
	void UC_6_14_PubblicazioneRaggiunta_InviataSenzaValidityDate() throws Exception {
		LocalDate ieri = LocalDate.now(ZoneId.of("Europe/Rome")).minusDays(1);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-014", null);
		documento.setDataPubblicazione(ieri.atStartOfDay());
		documentoFullRepository.save(documento);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-014", 1, 10.00, StatoVersamento.NON_ESEGUITO);

		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseCreateOk);
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelResponseV3>>) invocation -> PaymentPositionModelV3Utils.creaResponseGetPositionOk(invocation, StatusEnum.VALID));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		ArgumentCaptor<PaymentPositionModelV3> modelCaptor = ArgumentCaptor.forClass(PaymentPositionModelV3.class);
		verify(gpdApiV3).createPositionWithHttpInfo(any(), modelCaptor.capture(), any(), any());
		assertNull(modelCaptor.getValue().getPaymentOption().get(0).getValidityDate());
	}

	/** Posizione con due debitori, il secondo rimosso dopo l'ultima comunicazione. */
	private DocumentoFullEntity creaPosizioneConDebitoreRimosso(String codDocumento, OffsetDateTime comunicata) {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, codDocumento, comunicata);
		PdDebitoreFullEntity debitoreA = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 0, "RSSMRA80A01H501U", "Mario Rossi");
		PdDebitoreFullEntity debitoreB = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 1, "VRDLGI85B41F205Z", "Luigia Verdi");
		debitoreB.setDataRimozione(OffsetDateTime.now());
		pdDebitoreFullRepository.save(debitoreB);

		OpzionePagamentoFullEntity opzioneA = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreA.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		OpzionePagamentoFullEntity opzioneB = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreB.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ANNULLATA);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzioneA.getId(), codDocumento + "-A", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		VersamentoFullEntity rataB = PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzioneB.getId(), codDocumento + "-B", 1, 20.00, StatoVersamento.ANNULLATO);
		rataB.setNumeroRata(1);
		versamentoFullRepository.save(rataB);
		return documento;
	}

	@Test
	@DisplayName("Ritiro fallito per errore del GPD (500): nessuna ripubblicazione e nessuna marcatura come comunicata")
	void UC_6_15_RitiroFallito_NonRipubblica() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = creaPosizioneConDebitoreRimosso("DOC-015", comunicataIeri);

		Mockito.lenient().when(gpdApiV3.updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(false), any()))
				.thenThrow(new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error"));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, times(1)).updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(false), any());
		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(true), any());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isBefore(OffsetDateTime.now().minusHours(1)));
	}

	@Test
	@DisplayName("Ritiro con 404 (posizione non presente sul GPD): nulla da ritirare, si prosegue e la posizione viene creata")
	void UC_6_16_Ritiro404_ProseguiConCreazione() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = creaPosizioneConDebitoreRimosso("DOC-016", comunicataIeri);

		Mockito.lenient().when(gpdApiV3.updatePositionWithHttpInfo(any(), any(), any(), any(), any()))
				.thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND, "Not Found"));
		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseCreateOk);
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelResponseV3>>) invocation -> PaymentPositionModelV3Utils.creaResponseGetPositionOk(invocation, StatusEnum.VALID));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, times(1)).updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(false), any());
		verify(gpdApiV3, times(1)).updatePositionWithHttpInfo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(true), any());
		verify(gpdApiV3, times(1)).createPositionWithHttpInfo(any(), any(), any(), any());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));
	}

	@Test
	@DisplayName("Ritiro con dati non leggibili (metadata di una rata dell'opzione rimossa): nessuna chiamata al GPD e nessuna marcatura come comunicata")
	void UC_6_17_RitiroConMetadataNonLeggibili_NonRipubblica() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = creaPosizioneConDebitoreRimosso("DOC-017", comunicataIeri);

		VersamentoFullEntity rataRimossa = versamentoFullRepository.findAll().stream()
				.filter(v -> "DOC-017-B".equals(v.getCodVersamentoEnte())).findFirst().orElseThrow();
		SingoloVersamentoFullEntity voce = VersamentoUtils.creaSingoloVersamentoDefinito(
				VersamentoUtils.getNextSingoloVersamentoId(singoloVersamentoFullRepository), Costanti.CODDOMINIO, 1, 20.00,
				StatoSingoloVersamento.NON_ESEGUITO, "metadata non json", dominioRepository,
				Costanti.TIPO_CONTABILITA_ALTRO, Costanti.COD_CONTABILITA_GEN, Costanti.CODIBAN_ACCREDITO_DOM_1, null, ibanAccreditoRepository);
		voce.setIdVersamento(rataRimossa.getId());
		singoloVersamentoFullRepository.save(voce);

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), any(), any());

		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isBefore(OffsetDateTime.now().minusHours(1)));
	}

	private void mockCreazioneV3() throws Exception {
		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseCreateOk);
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelResponseV3>>) invocation -> PaymentPositionModelV3Utils.creaResponseGetPositionOk(invocation, StatusEnum.VALID));
	}

	private PaymentPositionModelV3 eseguiEOttieniPayloadCreate() throws Exception {
		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		ArgumentCaptor<PaymentPositionModelV3> modelCaptor = ArgumentCaptor.forClass(PaymentPositionModelV3.class);
		verify(gpdApiV3).createPositionWithHttpInfo(any(), modelCaptor.capture(), any(), any());
		return modelCaptor.getValue();
	}

	@Test
	@DisplayName("Piano rateale: una sola opzione con tutte le rate, ordinate per numero rata, con il suffisso della rata nella descrizione")
	void UC_6_18_PianoRateale_RateOrdinatePerNumeroRata() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-018", null);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.PIANO_RATEALE, StatoOpzionePagamento.DISPONIBILE);
		// create fuori ordine: l'ordine nel payload deve seguire numero_rata, non l'id
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-018-R3", 3, 30.00, StatoVersamento.NON_ESEGUITO);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-018-R1", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-018-R2", 2, 20.00, StatoVersamento.NON_ESEGUITO);
		mockCreazioneV3();

		PaymentPositionModelV3 payload = eseguiEOttieniPayloadCreate();

		assertEquals(1, payload.getPaymentOption().size());
		List<it.govpay.gpd.client.v3.beans.InstallmentModel> rate = payload.getPaymentOption().get(0).getInstallments();
		assertEquals(3, rate.size());
		for (int i = 0; i < 3; i++) {
			assertTrue(rate.get(i).getDescription().endsWith(" - rata " + (i + 1)), rate.get(i).getDescription());
			assertEquals((i + 1) * 1000L, rate.get(i).getAmount());
		}
	}

	@Test
	@DisplayName("Opzioni alternative ENTRO/OLTRE: una paymentOption per soglia, ciascuna con switchToExpired")
	void UC_6_19_EntroOltre_UnaOpzionePerSoglia() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-019", null);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity entro = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA_ENTRO, StatoOpzionePagamento.DISPONIBILE);
		entro.setDataScadenza(LocalDateTime.now().plusDays(10));
		opzionePagamentoFullRepository.save(entro);
		OpzionePagamentoFullEntity oltre = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA_OLTRE, StatoOpzionePagamento.DISPONIBILE);
		oltre.setDataScadenza(LocalDateTime.now().plusDays(40));
		opzionePagamentoFullRepository.save(oltre);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				entro.getId(), "DOC-019-E", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				oltre.getId(), "DOC-019-O", 1, 25.00, StatoVersamento.NON_ESEGUITO);
		mockCreazioneV3();

		PaymentPositionModelV3 payload = eseguiEOttieniPayloadCreate();

		List<PaymentOptionModelV3> opzioni = payload.getPaymentOption();
		assertEquals(2, opzioni.size());
		assertTrue(opzioni.stream().allMatch(o -> Boolean.TRUE.equals(o.isSwitchToExpired())));
		assertEquals(Set.of(1000L, 2500L),
				opzioni.stream().map(o -> o.getInstallments().get(0).getAmount()).collect(Collectors.toSet()));
	}

	@Test
	@DisplayName("Opzione ENTRO scaduta: esclusa dal payload, resta solo l'opzione OLTRE ancora valida")
	void UC_6_20_EntroScaduta_EsclusaDalPayload() throws Exception {
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-020", null);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity entro = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA_ENTRO, StatoOpzionePagamento.DISPONIBILE);
		entro.setDataScadenza(LocalDateTime.now().minusDays(5));
		opzionePagamentoFullRepository.save(entro);
		OpzionePagamentoFullEntity oltre = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA_OLTRE, StatoOpzionePagamento.DISPONIBILE);
		oltre.setDataScadenza(LocalDateTime.now().plusDays(40));
		opzionePagamentoFullRepository.save(oltre);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				entro.getId(), "DOC-020-E", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				oltre.getId(), "DOC-020-O", 1, 25.00, StatoVersamento.NON_ESEGUITO);
		mockCreazioneV3();

		PaymentPositionModelV3 payload = eseguiEOttieniPayloadCreate();

		assertEquals(1, payload.getPaymentOption().size());
		assertEquals(2500L, payload.getPaymentOption().get(0).getInstallments().get(0).getAmount());
	}

	private VersamentoFullEntity creaRataScaduta(Long idOpzione, String codVersamentoEnte, StatoVersamento stato) {
		VersamentoFullEntity rata = PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				idOpzione, codVersamentoEnte, 1, 10.00, stato);
		rata.setDataScadenza(OffsetDateTime.now().minusDays(5));
		return versamentoFullRepository.save(rata);
	}

	@Test
	@DisplayName("Annullamento con tutte le rate scadute: nessun PUT senza opzioni, la posizione viene eliminata con una DELETE")
	void UC_6_22_AnnullamentoRateScadute_Delete() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-022", comunicataIeri);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ANNULLATA);
		creaRataScaduta(opzione.getId(), "DOC-022", StatoVersamento.ANNULLATO);

		Mockito.lenient().when(gpdApiV3.deletePositionWithHttpInfo(any(), any(), any())).thenReturn(ResponseEntity.ok("deleted"));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));
	}

	@Test
	@DisplayName("Annullamento con tutte le rate scadute e DELETE rifiutata (409): la marcatura non avanza e si ritenta")
	void UC_6_23_AnnullamentoRateScadute_DeleteRifiutata_Rinviata() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-023", comunicataIeri);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ANNULLATA);
		creaRataScaduta(opzione.getId(), "DOC-023", StatoVersamento.ANNULLATO);

		Mockito.lenient().when(gpdApiV3.deletePositionWithHttpInfo(any(), any(), any()))
				.thenThrow(new org.springframework.web.client.HttpClientErrorException(org.springframework.http.HttpStatus.CONFLICT));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertFalse(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));
	}

	@Test
	@DisplayName("Debitore rimosso con tutte le rate scadute: il ritiro e' una DELETE, nessun PUT senza opzioni")
	void UC_6_24_DebitoreRimossoRateScadute_Delete() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-024", comunicataIeri);
		PdDebitoreFullEntity debitoreA = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 0, "RSSMRA80A01H501U", "Mario Rossi");
		PdDebitoreFullEntity debitoreB = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 1, "VRDLGI85B41F205Z", "Luigia Verdi");
		debitoreB.setDataRimozione(OffsetDateTime.now());
		pdDebitoreFullRepository.save(debitoreB);
		OpzionePagamentoFullEntity opzioneA = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreA.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		OpzionePagamentoFullEntity opzioneB = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreB.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ANNULLATA);
		creaRataScaduta(opzioneA.getId(), "DOC-024-A", StatoVersamento.NON_ESEGUITO);
		creaRataScaduta(opzioneB.getId(), "DOC-024-B", StatoVersamento.ANNULLATO);

		Mockito.lenient().when(gpdApiV3.deletePositionWithHttpInfo(any(), any(), any())).thenReturn(ResponseEntity.ok("deleted"));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
	}

	@Test
	@DisplayName("Debitore rimosso con rate scadute e DELETE rifiutata (500): nessuna ripubblicazione, la marcatura non avanza")
	void UC_6_25_DebitoreRimossoRateScadute_DeleteFallita_NonRipubblica() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-025", comunicataIeri);
		PdDebitoreFullEntity debitoreA = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 0, "RSSMRA80A01H501U", "Mario Rossi");
		PdDebitoreFullEntity debitoreB = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId(), 1, "VRDLGI85B41F205Z", "Luigia Verdi");
		debitoreB.setDataRimozione(OffsetDateTime.now());
		pdDebitoreFullRepository.save(debitoreB);
		OpzionePagamentoFullEntity opzioneA = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreA.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		OpzionePagamentoFullEntity opzioneB = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitoreB.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.ANNULLATA);
		creaRataScaduta(opzioneA.getId(), "DOC-025-A", StatoVersamento.NON_ESEGUITO);
		creaRataScaduta(opzioneB.getId(), "DOC-025-B", StatoVersamento.ANNULLATO);

		Mockito.lenient().when(gpdApiV3.deletePositionWithHttpInfo(any(), any(), any()))
				.thenThrow(new org.springframework.web.client.HttpServerErrorException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertFalse(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));
	}

	@Test
	@DisplayName("Aggiornamento con tutte le opzioni disponibili scadute: nessun PUT senza opzioni, la posizione viene eliminata e la marcatura avanza")
	void UC_6_26_AggiornamentoOpzioniScadute_Delete() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-026", comunicataIeri);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		creaRataScaduta(opzione.getId(), "DOC-026", StatoVersamento.NON_ESEGUITO);

		Mockito.lenient().when(gpdApiV3.deletePositionWithHttpInfo(any(), any(), any())).thenReturn(ResponseEntity.ok("deleted"));

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));
	}

	@Test
	@DisplayName("Opzioni disponibili una scaduta e una incongruente: nessuna DELETE, scarto definitivo")
	void UC_6_27_AggiornamentoScadutaEIncongruente_NessunaDelete() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-027", comunicataIeri);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity scaduta = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA_ENTRO, StatoOpzionePagamento.DISPONIBILE);
		OpzionePagamentoFullEntity incongruente = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA_OLTRE, StatoOpzionePagamento.DISPONIBILE);
		incongruente.setDataInizioValidita(LocalDateTime.now().plusDays(5));
		opzionePagamentoFullRepository.save(incongruente);
		creaRataScaduta(scaduta.getId(), "DOC-027-S", StatoVersamento.NON_ESEGUITO);
		VersamentoFullEntity rataIncongruente = PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				incongruente.getId(), "DOC-027-I", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		rataIncongruente.setDataScadenza(OffsetDateTime.now().plusDays(2));
		versamentoFullRepository.save(rataIncongruente);

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		verify(gpdApiV3, never()).deletePositionWithHttpInfo(any(), any(), any());
		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
		DocumentoFullEntity documentoAggiornato = documentoFullRepository.findById(documento.getId()).orElseThrow();
		assertTrue(documentoAggiornato.getDataUltimaComunicazioneAca().isAfter(comunicataIeri));
	}

	@Test
	@DisplayName("Proroga della scadenza dopo la DELETE: l'aggiornamento riceve 404 e la posizione viene ricreata")
	void UC_6_28_ProrogaDopoDelete_RicreataConCreazione() throws Exception {
		OffsetDateTime comunicataIeri = OffsetDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MILLIS);
		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-028", comunicataIeri);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		VersamentoFullEntity rata = creaRataScaduta(opzione.getId(), "DOC-028", StatoVersamento.NON_ESEGUITO);

		Mockito.lenient().when(gpdApiV3.deletePositionWithHttpInfo(any(), any(), any())).thenReturn(ResponseEntity.ok("deleted"));
		assertEquals("COMPLETED", jobOperatorTestUtils.startJob().getExitStatus().getExitCode());
		verify(gpdApiV3, times(1)).deletePositionWithHttpInfo(any(), any(), any());
		verify(gpdApiV3, never()).updatePositionWithHttpInfo(any(), any(), any(), any(), any());

		DocumentoFullEntity dopoDelete = documentoFullRepository.findById(documento.getId()).orElseThrow();
		rata.setDataScadenza(OffsetDateTime.now().plusDays(30));
		versamentoFullRepository.save(rata);
		dopoDelete.setDataUltimaModificaAca(OffsetDateTime.now());
		documentoFullRepository.save(dopoDelete);

		Mockito.lenient().when(gpdApiV3.updatePositionWithHttpInfo(any(), any(), any(), any(), any()))
				.thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND, "Not Found"));
		Mockito.lenient().when(gpdApiV3.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelV3>>) PaymentPositionModelV3Utils::creaResponseCreateOk);
		Mockito.lenient().when(gpdApiV3.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenAnswer((Answer<ResponseEntity<PaymentPositionModelResponseV3>>) invocation -> PaymentPositionModelV3Utils.creaResponseGetPositionOk(invocation, StatusEnum.VALID));

		assertEquals("COMPLETED", jobOperatorTestUtils.startJob().getExitStatus().getExitCode());

		verify(gpdApiV3, times(1)).updatePositionWithHttpInfo(any(), any(), any(), any(), any());
		verify(gpdApiV3, times(1)).createPositionWithHttpInfo(any(), any(), any(), any());
		verify(gpdApiV3, times(1)).deletePositionWithHttpInfo(any(), any(), any());
	}

	@Test
	@DisplayName("Coesistenza: una pendenza legacy e una posizione v3 nello stesso giro, ciascuna spedita una sola volta dal proprio step")
	void UC_6_21_PendenzaLegacyEPosizioneV3_Disgiunte() throws Exception {
		it.govpay.gpd.client.api.DebtPositionsApiApi gpdApiLegacy = mock(it.govpay.gpd.client.api.DebtPositionsApiApi.class);
		Mockito.lenient().when(gpdApiService.getGpdApi(any())).thenReturn(gpdApiLegacy);
		it.govpay.gpd.client.api.DebtPositionActionsApiApi gpdActionsApiLegacy = mock(it.govpay.gpd.client.api.DebtPositionActionsApiApi.class);
		Mockito.lenient().when(gpdApiService.getGpdActionsApi(any())).thenReturn(gpdActionsApiLegacy);
		Mockito.lenient().when(gpdApiService.getGpdBasePath(any())).thenReturn("http://fakehost:8080/");
		Mockito.lenient().when(gpdApiLegacy.createPositionWithHttpInfo(any(), any(), any(), any()))
				.thenAnswer(it.govpay.gpd.test.utils.PaymentPositionModelUtils::creaResponseCreatePaymentPositionModelOk);
		Mockito.lenient().when(gpdApiLegacy.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()))
				.thenAnswer(invocation -> it.govpay.gpd.test.utils.PaymentPositionModelUtils.creaResponseGetPositionOk(invocation,
						it.govpay.gpd.client.beans.PaymentPositionModelBaseResponse.StatusEnum.VALID));

		VersamentoUtils.creaVersamentoNonEseguitoMonovoceDefinito(versamentoFullRepository, singoloVersamentoFullRepository,
				applicazioneRepository, dominioRepository, ibanAccreditoRepository, objectMapper, true);

		DocumentoFullEntity documento = PosizioneDebitoriaUtils.creaDocumento(documentoFullRepository, applicazioneRepository, dominioRepository, "DOC-021", null);
		PdDebitoreFullEntity debitore = PosizioneDebitoriaUtils.creaDebitore(debitoreFullRepository, pdDebitoreFullRepository, documento.getId());
		OpzionePagamentoFullEntity opzione = PosizioneDebitoriaUtils.creaOpzione(opzionePagamentoFullRepository, debitore.getId(),
				TipologiaOpzionePagamento.SOLUZIONE_UNICA, StatoOpzionePagamento.DISPONIBILE);
		PosizioneDebitoriaUtils.creaRata(versamentoFullRepository, applicazioneRepository, dominioRepository,
				opzione.getId(), "DOC-021", 1, 10.00, StatoVersamento.NON_ESEGUITO);
		mockCreazioneV3();

		JobExecution jobExecution = jobOperatorTestUtils.startJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

		ArgumentCaptor<it.govpay.gpd.client.beans.PaymentPositionModel> legacyCaptor = ArgumentCaptor.forClass(it.govpay.gpd.client.beans.PaymentPositionModel.class);
		verify(gpdApiLegacy, times(1)).createPositionWithHttpInfo(any(), legacyCaptor.capture(), any(), any());
		assertTrue(!legacyCaptor.getValue().getIupd().contains("DOC-021"), "la rata della posizione v3 non deve passare dallo step legacy");

		ArgumentCaptor<PaymentPositionModelV3> v3Captor = ArgumentCaptor.forClass(PaymentPositionModelV3.class);
		verify(gpdApiV3, times(1)).createPositionWithHttpInfo(any(), v3Captor.capture(), any(), any());
		assertTrue(v3Captor.getValue().getIupd().contains("DOC-021"));
	}
}
