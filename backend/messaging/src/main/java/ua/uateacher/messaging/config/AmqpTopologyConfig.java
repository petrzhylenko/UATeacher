package ua.uateacher.messaging.config;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.Topology;

/** Broker topology as code (ARCH-04 §6.3, ARCH-07 §6.2): exchanges, dead letters, consumer queues. */
@Configuration(proxyBeanMethods = false)
public class AmqpTopologyConfig {
    /** A durable quorum queue for one consumer, dead-lettering to {@link Topology#DLX}. */
    static Queue consumerQueue(String name) {
        return QueueBuilder.durable(name)
                .quorum()
                .deadLetterExchange(Topology.DLX)
                .build();
    }

    @Bean
    Declarables baseTopology() {
        TopicExchange events = new TopicExchange(Topology.EVENTS, true, false);
        TopicExchange jobs = new TopicExchange(Topology.JOBS, true, false);
        FanoutExchange dlx = new FanoutExchange(Topology.DLX, true, false);
        Queue dlq = QueueBuilder.durable(Topology.DLQ).quorum().build();
        return new Declarables(events, jobs, dlx, dlq, BindingBuilder.bind(dlq).to(dlx));
    }

    @Bean
    Declarables documentQueues() {
        Queue process = consumerQueue(Topology.DOCUMENT_PROCESS_QUEUE);
        return new Declarables(
                process,
                BindingBuilder.bind(process)
                        .to(new TopicExchange(Topology.JOBS, true, false))
                        .with(MessageTypes.DOCUMENT_PROCESS));
    }

    @Bean
    Declarables workQueues() {
        Queue generate = consumerQueue(Topology.TASK_GENERATE_QUEUE);
        Queue evaluated = consumerQueue(Topology.WORK_EVALUATION_QUEUE);
        Queue gating = consumerQueue(Topology.WORK_GATING_QUEUE);
        TopicExchange events = new TopicExchange(Topology.EVENTS, true, false);
        return new Declarables(
                gating,
                BindingBuilder.bind(gating).to(events).with(MessageTypes.MASTERY_CHANGED),
                BindingBuilder.bind(gating).to(events).with(MessageTypes.GATING_OVERRIDE_CREATED),
                generate,
                BindingBuilder.bind(generate)
                        .to(new TopicExchange(Topology.JOBS, true, false))
                        .with(MessageTypes.TASK_GENERATE),
                evaluated,
                BindingBuilder.bind(evaluated)
                        .to(new TopicExchange(Topology.EVENTS, true, false))
                        .with(MessageTypes.EVALUATION_COMPLETED));
    }

    @Bean
    Declarables assessmentQueues() {
        Queue submitted = consumerQueue(Topology.ASSESSMENT_SUBMITTED_QUEUE);
        Queue run = consumerQueue(Topology.EVALUATION_RUN_QUEUE);
        Queue diagnostic = consumerQueue(Topology.DIAGNOSTIC_GENERATE_QUEUE);
        Queue enrollment = consumerQueue(Topology.ASSESSMENT_ENROLLMENT_QUEUE);
        return new Declarables(
                diagnostic,
                BindingBuilder.bind(diagnostic)
                        .to(new TopicExchange(Topology.JOBS, true, false))
                        .with(MessageTypes.DIAGNOSTIC_ITEM_GENERATE),
                enrollment,
                BindingBuilder.bind(enrollment)
                        .to(new TopicExchange(Topology.EVENTS, true, false))
                        .with(MessageTypes.ENROLLMENT_CHANGED),
                submitted,
                BindingBuilder.bind(submitted)
                        .to(new TopicExchange(Topology.EVENTS, true, false))
                        .with(MessageTypes.TASK_SUBMITTED),
                run,
                BindingBuilder.bind(run)
                        .to(new TopicExchange(Topology.JOBS, true, false))
                        .with(MessageTypes.EVALUATION_RUN));
    }

    @Bean
    Declarables knowledgeQueues() {
        // one consumer at a time: the handler updates per-student projections (ARCH-07 §6.2)
        Queue evaluated = QueueBuilder.durable(Topology.KNOWLEDGE_EVALUATION_QUEUE)
                .quorum()
                .singleActiveConsumer()
                .deadLetterExchange(Topology.DLX)
                .build();
        return new Declarables(
                evaluated,
                BindingBuilder.bind(evaluated)
                        .to(new TopicExchange(Topology.EVENTS, true, false))
                        .with(MessageTypes.EVALUATION_COMPLETED));
    }

    @Bean
    Declarables planningQueues() {
        Queue triggers = QueueBuilder.durable(Topology.PLANNING_TRIGGER_QUEUE)
                .quorum()
                .singleActiveConsumer()
                .deadLetterExchange(Topology.DLX)
                .build();
        TopicExchange events = new TopicExchange(Topology.EVENTS, true, false);
        return new Declarables(
                triggers,
                BindingBuilder.bind(triggers).to(events).with(MessageTypes.MASTERY_CHANGED),
                BindingBuilder.bind(triggers).to(events).with(MessageTypes.GAP_DETECTED),
                BindingBuilder.bind(triggers).to(events).with(MessageTypes.COMPETENCY_DECAYING),
                BindingBuilder.bind(triggers).to(events).with(MessageTypes.TASK_CREATED),
                BindingBuilder.bind(triggers).to(events).with(MessageTypes.TASK_STATUS_CHANGED));
    }

    @Bean
    Declarables commsQueues() {
        Queue notify = consumerQueue(Topology.COMMS_NOTIFY_QUEUE);
        TopicExchange events = new TopicExchange(Topology.EVENTS, true, false);
        return new Declarables(
                notify,
                BindingBuilder.bind(notify).to(events).with(MessageTypes.DOCUMENT_VERSION_PROCESSED),
                BindingBuilder.bind(notify).to(events).with(MessageTypes.EVALUATION_INCONCLUSIVE),
                BindingBuilder.bind(notify).to(events).with(MessageTypes.TASK_STATUS_CHANGED));
    }
}
