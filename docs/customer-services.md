# Customer support, discounts and gift cards

## Support

Signed-in customers use `/api/support/tickets` to list and open their own tickets. Read the thread at `/{id}` and reply at `/{id}/messages`. Listing uses an offset with 30 records per request. The owner supplies a UUID for opening and a separate request UUID per message. Retrying an unchanged request returns the existing thread. The status becomes `ANSWERED` after a staff reply and `AWAITING_SUPPORT` after a customer message.

The equivalent staff routes are under `/api/admin/support/tickets`. They require `SUPPORT_TICKETS`, granted to ADMIN and SUPERADMIN. Customers cannot view another customer's thread.

## Customer discounts

Set `discoverable` in the admin discount form or API to publish a coupon. Existing discounts default to private. The admin form accepts Gregorian dates in the format YYYY-MM-DD. It stores a start at midnight UTC and an end at the last second of the selected UTC day. Existing discount amounts, caps and minimum purchases use rial, as in cart and checkout.

`GET /api/customer/discounts` lists available offers and the account's previously claimed coupons, including expired coupons. The code appears only after `POST /api/customer/discounts/{id}/claim`. Claiming the same coupon twice is idempotent. It grants access to the code without consuming the global usage limit. Applying and completing a purchase still use the normal cart and checkout validation.

## Gift cards

`POST /api/giftcards` requires a per-purchase UUID `key` and a whole-toman amount from 1 through 10,000,000. The wallet debit and funded card are committed together. The same key and purchase data return the same card, debit and SMS state. A response contains a charged amount and debit ID only for the purchaser. Funded codes are single-use bearer codes, and redeeming one credits its value to the redeemer's wallet. An old card issued before V48 retains its recorded card balance and cannot mint wallet funds.

SMS is optional and requires a valid Iranian mobile number when selected. The server calls the configured provider after the debit and card commit. `SENT` means the provider accepted the request. `UNCONFIRMED` means provider acceptance could not be confirmed. `ATTEMPTING` is displayed as unconfirmed because a response may have been lost. An uncertain provider attempt is not automatically repeated. A committed card remains available with its code in the purchaser's list.
