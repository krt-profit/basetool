ALTER TABLE bank_linked_attempt
    ADD COLUMN cartel_bears_withdrawal_fee BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE bank_linked_attempt attempt
SET cartel_bears_withdrawal_fee = TRUE
FROM bank_booking_request request
WHERE request.linked_attempt_id = attempt.id
  AND request.type = 'WITHDRAWAL'
  AND request.requested_holder_id IS NULL;

ALTER TABLE bank_linked_attempt
    ADD CONSTRAINT chk_bank_linked_attempt_fee_bearer
        CHECK (NOT (cartel_bears_withdrawal_fee AND same_player));
