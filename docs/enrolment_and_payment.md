## Enroling a card

In order to perform a payment, a card needs to be enroled and tokenized first. First you must gather the necessary
information to perform an enrolment. This data is then sent to the ePayment Platform for tokenization.
The account number and NIN is used to identify the card that is to be tokenized. The EPP will then asynchronously send a
callback to the Integrator's Callback Server with the result of the enrolment, as well as any lifecycle changes from the
issuer. Your Callback Server must comply with our
[Integration Specification](./swagger/integrator_token_requestor_bankaxept.md).

The resulting Payment Token is then used as a reference to the account in subsequent payment requests.

In the case of an end customer revoking/deleting their payment source in the wallet a request should be sent to the
ePayment Platform to delete the token.

### Eligible banks.

In order to verify if a bank account is eligible for enrolment you might send a 4 digit bank identifier to
our [Eligible-Banks endpoint](https://epayment.bankaxept.no/swagger/integrator_token_requestor_bankaxept/). Where the
bank identifier is the first 4 digits of the bank account number.

This might be sent as an array of bank identifiers to verify multiple banks accounts at once.

As a synchronous response you will get all the bank identifiers in your request that are eligible for enrolment.

While the list of eligible banks is being constantly updated a 1 hour cache or similar is recommended to avoid
unnecessary calls. Evaluate as needed per your system.

### Tokenization

The tokenization request must include a `tokenRequestorReference`. It acts as a reference set by the Token Requestor to
uniquely identify an enrolment request.
EPP uses this reference in all communication with the token requestor about the enrolment status. It is recommended that
a unique value per enrolment is used. However, it is not a requirement.

### Token lifecycle

As updates occur with the underlying payment source EPP will send updates according to
our [Token Requestor Callback API](./swagger/integrator_token_requestor_callback.md) specification.

| Lifecyle update(s) | Description                                                                            |
|--------------------|----------------------------------------------------------------------------------------|
| Suspensions        | An update notifying of a token suspension, should not be implemented as a final state. |
| Resumptions        | An update notifying of a token resumption, the token may be used again for payments.   |
| Deletions          | The token should be considered deleted and not used again.                             |
| Expiry updates     | An update extending the expiry of a token.                                             |

### Account Number Enrolment Flow

```mermaid
sequenceDiagram
    participant Integrator
    participant AuthenticationProvider as Authentication Provider
    participant EPP as ePayment Platform
    Integrator ->> AuthenticationProvider: Request approval for nonce, accountNumber, and merchantName
    AuthenticationProvider ->> AuthenticationProvider: Create and sign approveAccount.v1 PermissionGrant
    AuthenticationProvider -->> Integrator: Signed PermissionGrant
    Integrator ->> Integrator: Create enrolmentData with nin and accountNumber
    Integrator ->> Integrator: Create authentication data with enrolmentData, iss, iat,<br/>and signed PermissionGrant
    Integrator ->> Integrator: Encrypt cardholder authentication data with the EPP public key
    Integrator ->> EPP: POST /v1/payment-tokens with messageId,<br/>tokenRequestorReference, and encryptedCardholderAuthenticationData
    activate EPP
    EPP -->> Integrator: 201 Created
    deactivate EPP
    EPP ->> EPP: Resolve account and enrol payment token
    EPP ->> Integrator: Asynchronous enrolment result callback
    activate Integrator
    Integrator -->> EPP: 200 OK
    deactivate Integrator
    note left of Integrator: An accepted callback contains paymentToken.<br/>When a wallet public encryption certificate was provided,<br/>it also contains encryptedAccountNumber.

    alt Subsequent token deletion
        Integrator ->> EPP: POST token deletion
        activate EPP
        EPP -->> Integrator: 200 OK
        deactivate EPP

    end

    alt Subsequent lifecycle update
        EPP ->> Integrator: Asynchronous token lifecycle update callback
        activate Integrator
        Integrator -->> EPP: 200 OK
        deactivate Integrator
        note left of Integrator: Suspension, resumption, deletion, and expiry updates<br/>are initiated by the ePayment Platform.

    end

```

### Network Token Enrolment Flow

Network token enrolment creates a BankAxept payment token from an existing primary network token. The associated card
must be cobadged with BankAxept. `NetworkTokenEnrolmentData` must contain `originalTokenId`.
`originalTokenRequestorId` is optional, but including it is strongly recommended because it can provide valuable
context when diagnosing network token enrolment issues.

You may provide EPP with a wallet public encryption certificate during onboarding. When provided, EPP encrypts and
includes `encryptedAccountNumber` in an accepted enrolment callback.

Create `NetworkTokenEnrolmentData` with `iss`, `iat`, `nin`, `bankIdentificationNumber`, and `originalTokenId`.
You may also include `originalTokenRequestorId`.
Sign this object with the integrator's private key as a compact JWS using `ES256` or `PS256`, and include the result as
`signedNetworkTokenEnrolmentData`. The ePayment Platform validates the signature, issuer, and timestamp, and uses the
bank identification number to route the enrolment request.

```mermaid
sequenceDiagram
    participant Integrator
    participant EPP as ePayment Platform
    Integrator ->> Integrator: Create NetworkTokenEnrolmentData with iss, iat, nin,<br/>bankIdentificationNumber, and originalTokenId
    note right of Integrator: originalTokenId is required.<br/>originalTokenRequestorId is optional but strongly recommended for diagnostics.
    Integrator ->> Integrator: Sign NetworkTokenEnrolmentData with the integrator's private key
    Integrator ->> Integrator: Create authentication data with signedNetworkTokenEnrolmentData
    Integrator ->> Integrator: Encrypt cardholder authentication data with the EPP public key
    Integrator ->> EPP: POST /v1/payment-tokens with messageId,<br/>tokenRequestorReference, and encryptedCardholderAuthenticationData
    activate EPP
    EPP -->> Integrator: 201 Created
    deactivate EPP
    EPP ->> EPP: Resolve network token and enrol payment token
    EPP ->> Integrator: Asynchronous enrolment result callback
    activate Integrator
    note left of Integrator: An accepted callback contains paymentToken.<br/>When a wallet public encryption certificate was provided,<br/>it also contains encryptedAccountNumber.
    Integrator -->> EPP: 200 OK
    deactivate Integrator
```

## Creating a payment

A full overview of all available fields for a payment can be found in
the [Payments Request](./swagger/integrator_merchant_bankaxept.md) component part our API spec.

### Payment Standard flow

Below is the Payment request's happy flow. Note that the PaymentId which
subsequent operations are performed with is contained in the asynchronous callback.

```mermaid
sequenceDiagram
    participant Integrator
    participant ePaymentPlatform
    Integrator ->> ePaymentPlatform: RequestPayment
    activate ePaymentPlatform
    ePaymentPlatform -->> Integrator: 200 OK.
    deactivate ePaymentPlatform
    ePaymentPlatform ->> ePaymentPlatform: Resolve Payment Status
    ePaymentPlatform ->> Integrator: Asynchronous Payment result callback!
    activate Integrator
    Integrator -->> ePaymentPlatform: 200 OK.
    deactivate Integrator
    note left of Integrator: The callback contains a paymentId <br/> which subsequent Transaction Operations are <br/> performed with.

    alt Subsequent operations (Capture, Refund, Cancel)
        Integrator ->> ePaymentPlatform: Transaction Operations.
        activate ePaymentPlatform
        ePaymentPlatform -->> Integrator: 200 OK
        deactivate ePaymentPlatform
        ePaymentPlatform ->> ePaymentPlatform: Resolve Payment Operation
        ePaymentPlatform ->> Integrator: Asynchronous Payment Operation result callback!
        activate Integrator
        Integrator -->> ePaymentPlatform: 200 OK.
        deactivate Integrator

    end 
```

### Creating a payment guidelines

`messageId`: The `messageId`field is considered the Integrator's unique identifier of a PaymentRequest, and can be used
in the case of a [Rollback Request](./swagger/integrator_merchant_bankaxept.md).
of an ongoing payment. The ePaymentPlatform performs duplicate controls on the `messageId` field, and acts idempotent on
requests with the same `messageId`. Therefore, it *must* be unique per separate payment request. Meaning that if
multiple are done for the same Order (for example a retry due to a previously failed payment request.), a new
`messageId` must be used.

`merchantOrderReference`: The `merchantOrderReference`field is considered a reference to the Merchant's Order which
might be distinct from the Integrator's own `messageId`.

#### Amount based test scenarios

When the payment request is sent with amounts between 1.00 and 1.99, then custom response codes will be triggered
according to the NISOK specification. This only affects the test environment.
Therefore, this range should only be used for intended testing purposes.

### Connection to enrolment and payment

Regardless of how you choose to implement the connection between the enrolment and payment, either using a third party
vendor or doing it all inside a single entity the `paymentToken` field
must have the **exact** same values as the `paymentToken` field in the enrolment callback for PSN and PAN.
As well as the same NNIN as used in Enrolment in the`PermissionGrant.sub` field which has the `nnin:123456789` format.

### Merchant name guidelines

In order to comply with our message format constraints `merchantDisplayName` must be matching the constraints specified
in our [API specification](./swagger/integrator_merchant_bankaxept.md).

In addition when you are operating as a Super Merchant (given that you are permitted thusly as part of your
configuration) you must include `superMerchantIdentifier*` where `superMerchantIdentifier`
is a unique identifier for the Super Merchant.
For example: `$walletName*$merchantName`.
The value should be the same as used in other equivalent setups.

### Callbacks

As an integrator processing payments you must integrate
the [Payment Callback API](./swagger/integrator_partner_bankaxept.md) to receive asynchronous updates on the status of
your payments.

## Recurring payments with merchant tokens

**PILOT/DEVELOPMENT:** recurring payments and merchant tokens are in pilot phase and may change.

1. The merchant sends a customer‑initiated payment with a `mandate` to `/v1/recurring/agreements`. The cardholder signs
   the payment and the mandate in a `mandate.v1` permission statement (see
   [Authentication Provider setup and guidelines](./authentication_interoperability.md#for-payment-with-mandate-merchant-tokens)).
   An amount of 0 is a zero-amount setup that only establishes the mandate. Use `validFrom` for a mandate that starts
   later, for example after a free trial.
2. When the payment is approved, the payment callback contains a `merchantTokenId`, and EPP starts the enrolment of a
   merchant token: a payment token bound to the merchant aggregator, which any of its merchants can charge.
3. When the merchant token is enrolled, EPP tells the merchant on the merchant callback `/v1/merchant-tokens` that it
   is active, and notifies the cardholder's wallet (`/v1/wallet/merchant-tokens`) or token requestor
   (`/v1/token-requestor/merchant-tokens`). The merchant never receives the token's card data. Delivery order between
   the payment callback and the merchant token callback is not guaranteed. If the callback is missing, the merchant
   can read the status with `GET /v1/merchant-tokens/{merchantTokenId}`.
   - `Rejected` is final; a new customer‑initiated payment is needed.
   - `Failed` is transient; retry with `POST /v1/merchant-tokens/{merchantTokenId}/enrolment`.
4. The merchant sends merchant‑initiated payments to `/v1/recurring/payments` with the `merchantTokenId`. Each payment
   must be within the mandate: amount, frequency, number of approved payments, and start and end date. Declined
   payments do not count towards `maxPayments` or `maxPaymentsPerPeriod`. A counted payment keeps counting after a
   partial reversal, refund or cancellation; only a full reversal removes it from the count. No-show fees and delayed
   charges never use up the mandate, but are only accepted when the mandate declares them in `additionalCharges`,
   within their own limits, and only for a qualifying underlying payment: an approved paying customer‑initiated payment
   or an approved `SCHEDULED` payment that is not fully reversed. A zero-amount setup (for example a guaranteed hotel
   booking) supports no-show fees but not delayed charges; delayed charges relate to the payment the service is charged
   with, such as the checkout payment, and must be received within the mandate's `withinDays` window, retries
   included. A declined customer‑initiated payment creates no merchant token, and rolling back an approved one
   terminates the merchant token, so neither can have no-show fees or delayed charges.
   To bind a payment to an order, put the order's `checkoutReference` in the signed payment; a mandate for one
   payment with a `checkoutReference` only accepts that reference.
   If EPP rejects a payment, the callback has an `errorCode` and, when a later
   attempt can succeed, `retryAfter`. Set `reason` for anything other than a scheduled payment, for example
   `RESUBMISSION` after a decline.
5. To change the price or other terms, or to move the merchant token to another of the cardholder's cards, send a new
   customer‑initiated payment with the existing `merchantTokenId`. The cardholder signs the mandate again (with new
   or unchanged terms), and pays with the card to use from now on. The merchant token and its count of payments are
   kept. A card change keeps the old card in use until the new one is ready.
6. The merchant, the wallet or the issuer can terminate the merchant token. Termination is final; the other parties are
   notified, and a new customer‑initiated payment with a new mandate is needed to charge the cardholder again.
   Captures, cancellations, refunds and settlement of existing payments work as for any other payment.
   Rolling back an approved customer‑initiated payment also terminates its merchant token; cancel the payment instead
   to keep it.
7. Suspensions and resumptions are temporary and are notified, with `reason` saying whether the merchant token or the
   card was suspended. Changes that keep the merchant token usable (card replaced, expiry extended, mandate changed)
   are sent to `/v1/merchant-tokens/updates`. A mandate change includes the new mandate, and the current mandate can
   always be read with `GET /v1/merchant-tokens/{merchantTokenId}`.
8. Wallets that opted in during onboarding are notified of each merchant‑initiated payment event (authorised,
   declined, rejected, captured, cancelled, refunded) with their merchant tokens, so they can show them to the
   cardholder.
9. Merchant tokens belong to the merchant aggregator. Any of its merchants (`merchantId`) can charge, look up and
   terminate them. If the merchant aggregator moves to another integrator, the new integrator takes over the merchant
   aggregator's credentials and can list all merchant tokens with `GET /v1/merchant-tokens`. Each entry contains the
   merchant token's status and current mandate, so the new integrator recovers the terms in effect from the API;
   the old integrator's credentials and signing certificates are revoked at the handover.

## Settlement and Cutoff

To create a Settlement you must send a [Cutoff request](./swagger/integrator_merchant_bankaxept.md).
The Cutoff request must contain a `merchantId` and `batchNumber` which will trigger a settlement for all transactions
tied to the corresponding `batchNumber`.
The `batchNumber` is tied to a payment request and is returned in the asynchronous callback to the Integrator's Callback
Server once a payment is successfully processed.
In the case of an error or timeout (for example due to a network issue), the request may be retried.

Once a Cutoff request is received the `batchNumber` will increase and the new value will be used for all the subsequent
payments until the next cutoff, at which point the `batchNumber` will increase again.

We recommend settling per merchant once a day.

Once a Settlement is successfully created the ePaymentPlatform will asynchronously send a callback to the Integrator's
Callback Server with the result of the Settlement.

## After the payment request

After the payment request has resolved with the asynchronous confirmation callback, the Integrator can perform the
following operations:
Note that all operations require both a `paymentId` and a unique `messageId` to be performed.

### Rollback

By utilizing the rollback request the Integrator can cancel an ongoing payment. The `messageId` field is used to
identify the payment to be rolled back.

General guidelines on when to rollback a payment:

* The Payment Request has been sent to the ePaymentPlatform but the Integrator has had technical issues receiving the
  callback *and* the Integrator believes it would be in the end customer's best interest to rollback the payment.
* The Payment Request has been sent but a `5xx`is received from the ePaymentPlatform.

### Cancellation

When you want to release any remaining un-captured funds related the transaction. This might be because:

* The Payment Request has been sent and successfully been processed, but for whatever reason the goods or services are
  not delivered to the end customer as expected.

### Capture

Must be performed within 7 days of the Payment Request. The `paymentId` is used to identify the payment to be captured.
Where 7 days is defined as `7*24 hours` from the time the Payment Request was sent.
May be performed with a partial amount.

> Note that in the case of a Payment Request being sent with `autoCapture` set to `true` the EPP will perform a Capture
> operation to finalize the payment immediately.

### Refund

May only be performed with an amount lower than or equal to the previously captured amount.
The standard support is that a refund must be performed within 30 days, though this may vary based on your agreement
with BankAxept.

#### Possible failure reasons Capture and Refund

As an integrator you should expect there to be corner cases where a capture or refund might fail.

This might be due to, but not limited to:

* Deletion of payment source.
* Risk/AML checks.
* Deletion or suspension of the customer relationship between end user and issuer bank.

#### Rollback of refund

A refund that requires a rollback `must` be rolled back within 1 day (24 hours) and for the full amount of the performed
refund. 
