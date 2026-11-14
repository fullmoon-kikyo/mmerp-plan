package com.factory.mes.technical;

import com.factory.mes.technical.application.TechnicalJobService;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@Profile("worker")
public class TechnicalWorker implements ApplicationRunner {
    private final TechnicalJobService jobs;
    public TechnicalWorker(TechnicalJobService jobs) { this.jobs=jobs; }
    @Override public void run(ApplicationArguments args) throws InterruptedException {
        String worker="technical-"+UUID.randomUUID();
        while(!Thread.currentThread().isInterrupted()) {
            try {
                var next=jobs.claim(worker);
                if(next.isEmpty()) { Thread.sleep(500);continue; }
                var claim=next.get();
                try {
                    if(TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("Computation must be outside a transaction");
                    long end=System.nanoTime()+claim.payload().durationMillis()*1_000_000L;
                    boolean owned=true;
                    while(System.nanoTime()<end && owned) { Thread.sleep(500);owned=jobs.heartbeat(claim); }
                    if(owned && jobs.complete(claim)) LoggerFactory.getLogger(getClass()).info("technical_job_completed jobId={} workerId={}",claim.id(),worker);
                } catch(InterruptedException interrupted) { throw interrupted; }
                catch(RuntimeException failure) {
                    jobs.fail(claim);
                    LoggerFactory.getLogger(getClass()).warn("technical_job_failed jobId={} type={}",claim.id(),failure.getClass().getSimpleName());
                }
            } catch(InterruptedException interrupted) { Thread.currentThread().interrupt();throw interrupted; }
            catch(RuntimeException unavailable) {
                LoggerFactory.getLogger(getClass()).warn("technical_worker_dependency_failure type={}",unavailable.getClass().getSimpleName());
                Thread.sleep(1000);
            }
        }
    }
}
