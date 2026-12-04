package it.govpay.gpd.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.test.JobLauncherTestUtils;
import org.springframework.batch.test.JobRepositoryTestUtils;
import org.springframework.batch.test.context.SpringBatchTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import it.govpay.gpd.Application;
import it.govpay.gpd.client.api.DebtPositionActionsApiApi;
import it.govpay.gpd.client.api.DebtPositionsApiApi;
import it.govpay.gpd.client.beans.PaymentOptionModel;
import it.govpay.gpd.client.beans.PaymentPositionModel;
import it.govpay.gpd.client.beans.PaymentPositionModelBaseResponse;
import it.govpay.gpd.client.beans.PaymentPositionModelBaseResponse.StatusEnum;
import it.govpay.gpd.client.beans.ProblemJson;
import it.govpay.gpd.client.beans.Stamp;
import it.govpay.gpd.client.beans.TransferMetadataModel;
import it.govpay.gpd.client.beans.TransferModel;
import it.govpay.gpd.service.GpdApiService;
import it.govpay.gpd.test.costanti.Costanti;
import it.govpay.gpd.test.entity.VersamentoFullEntity;
import it.govpay.gpd.test.utils.GpdUtils;
import it.govpay.gpd.test.utils.PaymentPositionModelUtils;
import it.govpay.gpd.test.utils.VersamentoUtils;


@SpringBootTest(classes = Application.class)
@EnableAutoConfiguration
@DisplayName("Test Invio GPD")
@DirtiesContext(classMode = ClassMode.BEFORE_EACH_TEST_METHOD)
@ActiveProfiles("test")
@ExtendWith(MockitoExtension.class)
@SpringBatchTest
class UC_1_HappyPathTest extends UC_00_BaseTest {

	@MockitoBean
	GpdApiService gpdApiService;

	@Autowired
	private JobLauncherTestUtils jobLauncherTestUtils;

	@Autowired
	private JobRepositoryTestUtils jobRepositoryTestUtils;

	@Autowired
	@Qualifier(value = "gpdSenderJob")
	private Job job;

	@Value("${it.govpay.gpd.batch.dbreader.sogliaTemporaleRicercaPendenze.numeroGiorni:7}")
	private Integer numeroGiorni;

	DebtPositionsApiApi gpdApi;
	DebtPositionActionsApiApi gpdActionsApi;

	private void initailizeJobLauncherTestUtils() {
		jobLauncherTestUtils.setJob(job);
	}

	@AfterEach
    void tearDown() {
        jobRepositoryTestUtils.removeJobExecutions();
    }

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		MockitoAnnotations.openMocks(this);
		this.cleanDB();

		gpdApi = Mockito.mock(DebtPositionsApiApi.class);
		gpdActionsApi = Mockito.mock(DebtPositionActionsApiApi.class);

		Mockito.lenient().when(gpdApiService.getGpdApi(any())).thenReturn(gpdApi);
		Mockito.lenient().when(gpdApiService.getGpdActionsApi(any())).thenReturn(gpdActionsApi);
		Mockito.lenient().when(gpdApiService.getGpdBasePath(any())).thenReturn("http://fakehost:8080/");

		initailizeJobLauncherTestUtils();
	}
	
	@Test
	void TC_01_EmptyRunTest() throws Exception {
		Mockito.lenient()
		.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
				)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
					@Override
					public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
						return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
					}
				});

		initailizeJobLauncherTestUtils();
		JobExecution jobExecution = jobLauncherTestUtils.launchJob();
		assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());
	}

	@Test
	void TC_02_SendTestOk() throws Exception {
		try {

			// creazione versamento da spedire
			this.creaVersamentoNonEseguito();
			
			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});
			
			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}

	@Test
	void TC_03_SendTest_KO() throws Exception {
		try {

			// creazione versamento da spedire
			this.creaVersamentoNonEseguitoDefinitoConIbanAppoggio();

			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<ProblemJson>>() {
						@Override
						public ResponseEntity<ProblemJson> answer(InvocationOnMock invocation) throws Throwable {
							return GpdUtils.creaResponseKo(invocation, HttpStatus.SERVICE_UNAVAILABLE);
						}
					});

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}
	
	@Test
	void TC_04_SendTestPendenzeMultipleOk() throws Exception {
		try {

			// creazione versamento da spedire
			this.creaVersamentoNonEseguito();
			this.creaVersamentoNonEseguitoDefinito();
			this.creaVersamentoNonEseguitoMBT();
			VersamentoFullEntity versamentoGpdEntity = this.creaVersamentoNonEseguito();
			versamentoGpdEntity.setDataScadenza(OffsetDateTime.now().plusDays(30));
			this.versamentoFullRepository.save(versamentoGpdEntity);
			
			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});
			
			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});
			
			Mockito.lenient()
			.when(gpdActionsApi.publishPositionWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponsePublishPositionOk(invocation);
						}
					});

			assertEquals(4, this.versamentoFullRepository.count());
			assertEquals(4, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(4, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(4, this.versamentoFullRepository.count());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(4, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}
	
	@Test
	void TC_05_SendTestPendenzaConRataOk() throws Exception {
		try {

			// creazione versamento da spedire
			this.creaVersamentoNonEseguitoConRata(Costanti.COD_RATA_01);
			
			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							PaymentPositionModel paymentPositionModel = invocation.getArgument(1);
							List<PaymentOptionModel> paymentOption = paymentPositionModel.getPaymentOption();
							assertNotNull(paymentOption);
							assertEquals(true, paymentOption.get(0).isIsPartialPayment());
							
							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});
			
			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}
	
	@Test
	void TC_06_SendTestPendenzaConMetadataOk() throws Exception {
		try {

			// creazione versamento da spedire
			this.creaVersamentoNonEseguitoConMetadata();
			
			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							PaymentPositionModel paymentPositionModel = invocation.getArgument(1);
							List<PaymentOptionModel> paymentOption = paymentPositionModel.getPaymentOption();
							assertNotNull(paymentOption);
							
							PaymentOptionModel paymentOptionModel = paymentOption.get(0);
							
							List<TransferModel> transferList = paymentOptionModel.getTransfer();
							assertNotNull(transferList);
							for (TransferModel transferModel : transferList) {
								List<TransferMetadataModel> transferMetadata = transferModel.getTransferMetadata();
								assertNotNull(transferMetadata);
								assertEquals(1, transferMetadata.size());
								
								TransferMetadataModel transferMetadataModel = transferMetadata.get(0);
								assertEquals("chiave", transferMetadataModel.getKey());
								assertEquals("valore", transferMetadataModel.getValue());
							}
							
							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});
			
			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}
	
	@Test
	void TC_07_SendTestPendenzaMultivoceOk() throws Exception {
		try {

			// creazione versamento da spedire
			this.creaVersamentoNonEseguitoMultivoceDefinito();
			
			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							PaymentPositionModel paymentPositionModel = invocation.getArgument(1);
							List<PaymentOptionModel> paymentOption = paymentPositionModel.getPaymentOption();
							assertNotNull(paymentOption);
							
							PaymentOptionModel paymentOptionModel = paymentOption.get(0);
							
							List<TransferModel> transferList = paymentOptionModel.getTransfer();
							assertNotNull(transferList);
							assertEquals(2, transferList.size());
							
							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});
			
			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}
	
	@Test
	void TC_08_SendTestPendenzaSenzaIUV() throws Exception {
		try {

			// creazione versamento da spedire
			VersamentoFullEntity creaVersamentoNonEseguitoMultivoceDefinito = this.creaVersamentoNonEseguitoMultivoceDefinito();
			
			creaVersamentoNonEseguitoMultivoceDefinito.setIuvVersamento(null);
			
			this.versamentoFullRepository.save(creaVersamentoNonEseguitoMultivoceDefinito);
			
			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							PaymentPositionModel paymentPositionModel = invocation.getArgument(1);
							List<PaymentOptionModel> paymentOption = paymentPositionModel.getPaymentOption();
							assertNotNull(paymentOption);
							
							PaymentOptionModel paymentOptionModel = paymentOption.get(0);
							
							List<TransferModel> transferList = paymentOptionModel.getTransfer();
							assertNotNull(transferList);
							assertEquals(2, transferList.size());
							
							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});
			
			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}
	
	@Test
	void TC_09_SendTestPendenzaValiditaDecorsa() throws Exception {
		try {

			// creazione versamento da spedire
			VersamentoFullEntity creaVersamentoNonEseguitoMultivoceDefinito = this.creaVersamentoNonEseguitoMultivoceDefinito();
			
			creaVersamentoNonEseguitoMultivoceDefinito.setDataScadenza(OffsetDateTime.now().minusDays(1));
			
			this.versamentoFullRepository.save(creaVersamentoNonEseguitoMultivoceDefinito);
			
			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							PaymentPositionModel paymentPositionModel = invocation.getArgument(1);
							List<PaymentOptionModel> paymentOption = paymentPositionModel.getPaymentOption();
							assertNotNull(paymentOption);
							
							PaymentOptionModel paymentOptionModel = paymentOption.get(0);
							
							List<TransferModel> transferList = paymentOptionModel.getTransfer();
							assertNotNull(transferList);
							assertEquals(2, transferList.size());
							
							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});
			
			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}
	
	@Test
	void TC_10_SendTestPendenzaConIUVISO11640() throws Exception {
		try {

			// creazione versamento da spedire
			VersamentoFullEntity creaVersamentoNonEseguitoMultivoceDefinito = this.creaVersamentoNonEseguitoMultivoceDefinito();
			
			creaVersamentoNonEseguitoMultivoceDefinito.setIuvVersamento("RF24000000000000000000610");
			
			this.versamentoFullRepository.save(creaVersamentoNonEseguitoMultivoceDefinito);
			
			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							PaymentPositionModel paymentPositionModel = invocation.getArgument(1);
							List<PaymentOptionModel> paymentOption = paymentPositionModel.getPaymentOption();
							assertNotNull(paymentOption);
							
							PaymentOptionModel paymentOptionModel = paymentOption.get(0);
							
							List<TransferModel> transferList = paymentOptionModel.getTransfer();
							assertNotNull(transferList);
							assertEquals(2, transferList.size());
							
							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});
			
			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}

	@Test
	void TC_11_SendTestPendenzaMBTCategoryNotNull() throws Exception {
		try {

			// creazione versamento con Marca da Bollo Telematica
			this.creaVersamentoNonEseguitoMBT();

			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							PaymentPositionModel paymentPositionModel = invocation.getArgument(1);
							List<PaymentOptionModel> paymentOption = paymentPositionModel.getPaymentOption();
							assertNotNull(paymentOption);

							PaymentOptionModel paymentOptionModel = paymentOption.get(0);

							List<TransferModel> transferList = paymentOptionModel.getTransfer();
							assertNotNull(transferList);
							assertEquals(1, transferList.size());

							TransferModel transferModel = transferList.get(0);

							// Verifica che lo stamp sia presente (MBT)
							Stamp stamp = transferModel.getStamp();
							assertNotNull(stamp, "Lo stamp deve essere presente per la Marca da Bollo Telematica");
							assertNotNull(stamp.getHashDocument());
							assertNotNull(stamp.getProvincialResidence());
							assertNotNull(stamp.getStampType());

							// Verifica che la category sia valorizzata anche per MBT
							String category = transferModel.getCategory();
							assertNotNull(category, "La category deve essere valorizzata anche per la Marca da Bollo Telematica");

							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});

			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(1, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertEquals(1, this.versamentoFullRepository.count());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));
			assertEquals(1, this.versamentoRepository.count());

		} finally {
			this.cleanDB();
		}
	}

	@Test
	@DisplayName("La causale, letta in chiaro dalla vista, e' la descrizione dell'opzione inviata a GPD (#84)")
	void TC_12_SendTestCausaleInChiaro() throws Exception {
		try {
			String causale = "Tassa rifiuti: città di Forlì, è già pagata € 12,50";
			VersamentoFullEntity versamento = this.creaVersamentoNonEseguito();
			versamento.setCausaleVersamento(causale);
			this.versamentoFullRepository.save(versamento);

			AtomicReference<PaymentPositionModel> inviata = new AtomicReference<>();
			Mockito.lenient()
			.when(gpdApi.createPositionWithHttpInfo(any(), any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModel>>() {
						@Override
						public ResponseEntity<PaymentPositionModel> answer(InvocationOnMock invocation) throws Throwable {
							inviata.set(invocation.getArgument(1));
							return PaymentPositionModelUtils.creaResponseCreatePaymentPositionModelOk(invocation);
						}
					});

			Mockito.lenient()
			.when(gpdApi.getOrganizationDebtPositionByIUPDWithHttpInfo(any(), any(), any()
					)).thenAnswer(new Answer<ResponseEntity<PaymentPositionModelBaseResponse>>() {
						@Override
						public ResponseEntity<PaymentPositionModelBaseResponse> answer(InvocationOnMock invocation) throws Throwable {
							return PaymentPositionModelUtils.creaResponseGetPositionOk(invocation, StatusEnum.VALID);
						}
					});

			JobExecution jobExecution = jobLauncherTestUtils.launchJob();
			assertEquals("COMPLETED", jobExecution.getExitStatus().getExitCode());

			assertNotNull(inviata.get());
			assertEquals(causale, inviata.get().getPaymentOption().get(0).getDescription());
			assertEquals(0, VersamentoUtils.countVersamentiDaSpedire(this.versamentoGpdRepository, this.numeroGiorni));

		} finally {
			this.cleanDB();
		}
	}
}
