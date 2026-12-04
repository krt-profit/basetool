-- A personal holder's attempt without a custodian is an account payout to the holder or a handover
-- deposit into a designated account; the confirming Bank employee picks the custodian (ADR-0438).
ALTER TABLE job_order_linked_money_attempt
    ADD COLUMN destination_bank_account_id UUID GENERATED ALWAYS AS (
        CASE WHEN bank_type = 'TRANSFER' THEN bank_target_account_id ELSE bank_account_id END
    ) STORED,
    DROP CONSTRAINT fk_order_attempt_destination_account_holding,
    DROP CONSTRAINT chk_order_attempt_holding,
    ADD CONSTRAINT fk_order_attempt_destination_account_holding
        FOREIGN KEY (order_id, destination_account_holding_id, destination_bank_account_id)
        REFERENCES job_order_money_account_holding (order_id, id, bank_account_id),
    ADD CONSTRAINT chk_order_attempt_holding
        CHECK (
            (destination_account_holding_id IS NULL
                AND num_nonnulls(holder_id, account_holding_id) = 1
                AND (holder_id IS NOT NULL) = (selection_kind IS NOT NULL)
                AND (holder_id IS NOT NULL OR bank_custodian_id IS NULL)
                AND (holder_id IS NULL OR bank_custodian_id IS NOT NULL
                    OR (bank_account_id IS NOT NULL AND actual_payment
                        AND destination_holder_id IS NULL AND (
                            (kind = 'PROVISION' AND bank_type = 'WITHDRAWAL' AND recipient_id IS NULL
                                AND fee_funding = 'BANK_SOURCE' AND source_binding = 0)
                            OR (kind = 'HANDOVER' AND bank_type = 'DEPOSIT' AND recipient_id IS NOT NULL
                                AND fee_funding = 'DEPOSITOR'))))
                AND (holder_id IS NOT NULL AND bank_type IN ('TRANSFER', 'HOLDER_TRANSFER')) =
                    (bank_target_custodian_id IS NOT NULL)
                AND (account_holding_id IS NULL OR (
                    destination_holder_id IS NULL
                    AND num_nonnulls(selected_ref, selected_user_id, selected_accountless_name) = 0
                    AND (
                        (kind = 'PROVISION' AND bank_type IN ('DEPOSIT', 'AUTHORISATION'))
                        OR (kind IN ('PURPOSE_HANDOVER', 'REQUESTER_RETURN') AND bank_type = 'TRANSFER'
                            AND NOT actual_payment AND recipient_id IS NOT NULL AND commitment_id IS NULL
                            AND provision = 0 AND actual_fee = 0 AND fee_funding = 'NONE')
                        OR (kind = 'HANDOVER' AND bank_type = 'WITHDRAWAL'
                            AND actual_payment AND recipient_id IS NOT NULL AND commitment_id IS NULL
                            AND provision = 0 AND fee_funding = 'KRT' AND source_binding = amount)
                    )
                )))
            OR (destination_account_holding_id IS NOT NULL
                AND account_holding_id IS NULL
                AND destination_holder_id IS NULL
                AND selection_kind IS NULL
                AND num_nonnulls(selected_ref, selected_user_id, selected_accountless_name) = 0
                AND bank_account_id IS NOT NULL
                AND bank_custodian_id IS NULL
                AND bank_target_custodian_id IS NULL
                AND commitment_id IS NULL
                AND provision = 0
                AND (
                    (bank_type = 'DEPOSIT' AND actual_payment AND fee_funding = 'DEPOSITOR' AND (
                        (kind = 'COLLECTION' AND holder_id IS NOT NULL AND recipient_id IS NULL
                            AND source_binding = amount)
                        OR (kind = 'REQUESTER_RETURN' AND holder_id IS NULL AND recipient_id IS NOT NULL
                            AND source_binding = 0)))
                    OR (bank_type = 'TRANSFER' AND kind = 'REQUESTER_RETURN' AND NOT actual_payment
                        AND holder_id IS NULL AND recipient_id IS NOT NULL
                        AND fee_funding = 'NONE' AND actual_fee = 0 AND source_binding = 0)
                ))
        );

DROP INDEX idx_order_attempt_destination_account_holding;
CREATE INDEX idx_order_attempt_destination_account_holding
    ON job_order_linked_money_attempt (order_id, destination_account_holding_id, destination_bank_account_id);
