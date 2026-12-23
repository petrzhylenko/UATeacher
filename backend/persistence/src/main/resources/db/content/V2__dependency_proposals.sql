-- UATCHR-0044 (D-118): AI-proposed prerequisite links between program outcomes go through review like the outcomes.
ALTER TABLE content.proposal DROP CONSTRAINT proposal_proposal_type_check;
ALTER TABLE content.proposal ADD CONSTRAINT proposal_proposal_type_check
    CHECK (proposal_type IN ('COMPETENCY','LEARNING_MATERIAL','COMPETENCY_DEPENDENCY'));
