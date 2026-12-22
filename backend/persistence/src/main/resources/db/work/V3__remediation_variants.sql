-- Remediation and exam variants (S-08.5, W3, W5, D-111).

-- W3: the competencies whose PROFICIENT level reopens a task blocked for REMEDIATION.
ALTER TABLE work.learning_task
    ADD COLUMN remediation_competency_ids uuid[] NOT NULL DEFAULT '{}';

-- A request may ask for an Examiner task, a remedial task for a blocked one, or a fresh variant of an Examiner task.
ALTER TABLE work.task_generation_request
    ADD COLUMN mode                 text NOT NULL DEFAULT 'TRAINER' CHECK (mode IN ('TRAINER','EXAMINER')),
    ADD COLUMN remedial_for_task_id uuid REFERENCES work.learning_task (id),
    ADD COLUMN variant_of_task_id   uuid REFERENCES work.learning_task (id),
    ADD CHECK (remedial_for_task_id IS NULL OR variant_of_task_id IS NULL);
CREATE INDEX task_generation_request_variant_idx ON work.task_generation_request (variant_of_task_id)
    WHERE variant_of_task_id IS NOT NULL;

-- W6 with W5: items of a frozen task never change, but a new variant may be added while no attempt has used it.
CREATE OR REPLACE FUNCTION work.reject_frozen_item_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM work.learning_task t
               WHERE t.id = COALESCE(NEW.task_id, OLD.task_id) AND t.content_frozen_at IS NOT NULL) THEN
        IF TG_OP = 'INSERT' AND NEW.variant_no > 1
           AND NOT EXISTS (SELECT 1 FROM work.task_attempt a
                           WHERE a.task_id = NEW.task_id AND a.variant_no = NEW.variant_no) THEN
            RETURN NEW;
        END IF;
        RAISE EXCEPTION 'task content is frozen (W6)';
    END IF;
    RETURN COALESCE(NEW, OLD);
END $$;
