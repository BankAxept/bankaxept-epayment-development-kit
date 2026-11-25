# Recurring Payments

BankAxept ePayment supports recurring payments. This allows a merchant to charge a cardholder on either a fixed or an
unfixed schedule, within a mandate the cardholder has approved.

**PILOT/DEVELOPMENT:** recurring payments and merchant tokens are in pilot phase and may change.

## Core Concepts And Terminology

| Concept        | Description                                                                                                                                                         |
|----------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| CIT            | Customer Initiated Transaction. A transaction initiated by the customer, where the customer is present and actively involved.                                      |
| MIT            | Merchant Initiated Transaction. A transaction initiated by the merchant, where the customer is not present and does not actively participate.                      |
| Mandate        | The terms the cardholder approves for future MITs: type, amount limit, frequency, number of payments, validity and additional charges. EPP enforces it on every MIT. |
| Merchant token | A payment token bound to the merchant aggregator, created after an approved CIT with a mandate. Any of the merchant aggregator's merchants can use it for MITs.     |

## Flow

The merchant sends a CIT with a `mandate` to `/v1/recurring/agreements`. The cardholder approves the payment and the
mandate with DSCA, in a `mandate.v1` permission statement. When the payment is approved, EPP enrols a merchant token and
notifies the merchant when it is active. The merchant then sends signed MITs to `/v1/recurring/payments` with the
`merchantTokenId`, and EPP rejects any MIT that is outside the mandate.

The full procedure, including zero-amount setups, mandate and card changes, termination, suspension and the error
codes, is described in [Recurring payments with merchant tokens](./enrolment_and_payment.md#recurring-payments-with-merchant-tokens).
The `mandate.v1` permission statement is described in
[Authentication Provider setup and guidelines](./authentication_interoperability.md#for-payment-with-mandate-merchant-tokens).

```mermaid
sequenceDiagram
    participant Integrator
    participant ePaymentPlatform
    Integrator ->> ePaymentPlatform: CIT with mandate (/v1/recurring/agreements).
    ePaymentPlatform -->> Integrator: 200 OK.
    ePaymentPlatform ->> Integrator: Payment callback with merchantTokenId.
    ePaymentPlatform ->> Integrator: Merchant token callback (/v1/merchant-tokens): Active.

    alt Subsequent MITs
        Integrator ->> ePaymentPlatform: Signed MIT with merchantTokenId (/v1/recurring/payments).
        ePaymentPlatform -->> Integrator: 200 OK.
        ePaymentPlatform ->> ePaymentPlatform: Check the mandate and authorise.
        ePaymentPlatform ->> Integrator: Payment callback.
    end

    opt Termination
        Integrator ->> ePaymentPlatform: POST /v1/merchant-tokens/{merchantTokenId}/termination.
        ePaymentPlatform -->> Integrator: 202 Accepted.
    end
```

## Migration from recurring agreements

The earlier pilot contract identified a recurring agreement with an `agreementId`, treated `type`, `interval` and
`count` as informational only, and terminated an agreement with a `DELETE` request. Merchant tokens replace this
contract without a transition period:

- From the cutover, MITs must contain `merchantTokenId`; an MIT with only an `agreementId` is rejected.
- The payment callback for `/v1/recurring/agreements` returns `merchantTokenId` instead of `agreementId`.
- The `DELETE` termination of a recurring agreement is removed. Merchant tokens are terminated with
  `POST /v1/merchant-tokens/{merchantTokenId}/termination`.
- Recurring agreements created before the cutover are not converted into merchant tokens. BankAxept terminates them
  at the cutover. To keep charging a cardholder, send a new CIT with a `mandate`, approved by the cardholder, after
  the cutover.

BankAxept agrees the cutover date with each pilot merchant.
