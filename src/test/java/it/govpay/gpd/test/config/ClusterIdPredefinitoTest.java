package it.govpay.gpd.test.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;

import it.govpay.common.batch.config.ClusterIdPredefinito;
import it.govpay.common.batch.metrics.BatchMetricsNodo;
import it.govpay.common.batch.runner.JobExecutionHelper;
import it.govpay.gpd.Application;
import it.govpay.gpd.gde.service.GdeService;

/**
 * Senza {@code it.govpay.gpd.batch.clusterId} il cluster-id e' quello predefinito del nodo, uguale per
 * il {@link JobExecutionHelper}, per gli eventi del GDE e per il tag {@code nodo} delle metriche
 * (govpay-common#35, #36). Il caso con la proprieta' impostata e' in {@link ClusterIdConfiguratoTest}.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class ClusterIdPredefinitoTest {

    @Autowired
    private JobExecutionHelper jobExecutionHelper;

    @Autowired
    private GdeService gdeService;

    @Autowired
    private BatchMetricsNodo batchMetricsNodo;

    @Test
    void usaIlClusterIdPredefinitoDelNodo() {
        String atteso = ClusterIdPredefinito.valore();

        assertThat(jobExecutionHelper.getClusterId()).isEqualTo(atteso);
        assertThat(ReflectionTestUtils.getField(gdeService, "clusterId")).isEqualTo(atteso);
        assertThat(batchMetricsNodo.valore()).isEqualTo(atteso);
    }
}
