# Design decisions

## M1 - Role-owned marketplace screens

Three alternatives were compared using the M1 weights (usability 30, simplicity
20, performance 20, testability 15, backward compatibility 15).

| Design | Usability | Simplicity | Performance | Testability | Compatibility | Weighted total / 100 |
|---|---:|---:|---:|---:|---:|---:|
| A. Three role-specific frames sharing MarketplaceService and small common display helpers | 5 | 4 | 4 | 5 | 3 | 86 |
| B. One role-strategy frame that conditionally builds role-specific sections | 3 | 5 | 4 | 3 | 5 | 78 |
| C. Three thin frames composed from reusable role panels and tab builders | 4 | 3 | 4 | 4 | 4 | 76 |

**Winner: A.** It matches the role boundaries directly, is easy to review for
forbidden controls and access guards, and keeps marketplace rules in the
existing service. Small shared presentation helpers may be used, but role
behavior and entry points will stay explicit.

**Rejected:** B keeps the current shared-screen coupling and makes accidental
cross-role controls easier to introduce. C adds component indirection before
the role-specific flows are understood and makes the screen ownership less
obvious. Separate branch spikes were not cost-effective because each candidate
requires the same schema-independent service and UI foundation.

## T1 - Marketplace lifecycle

Alternatives were compared using reliability (35), simplicity (25), testability
(25), and backward compatibility (15), with each score from 1 to 5.

| Design | Reliability | Simplicity | Testability | Compatibility | Weighted total / 100 |
|---|---:|---:|---:|---:|---:|
| A. Expire deals and food in one transaction; route timeouts and user cancellations through the marketplace service | 5 | 4 | 5 | 5 | 95 |
| B. Run separate food/deal expiry updates, then send notices afterward | 2 | 4 | 3 | 4 | 61 |
| C. Put expiry behavior in database triggers/events | 4 | 2 | 2 | 1 | 51 |

**Winner: A.** The current schema already stores the deal thread and
notifications, so one transaction can keep food status, all affected deals,
messages, and notices consistent. A service-level timeout sweep and
role-guarded cancellation methods are directly testable without adding schema
or database-specific background jobs.

**Rejected:** B can leave an expired food item with reserved open deals or
commit a deal status without its message/notifications. C makes UI-triggered
tests and upgrades harder and adds database-specific behavior without improving
the current transactional model.

## T2 - Marketplace data integrity

Alternatives were compared using data safety (40), simplicity (25), testability
(20), and compatibility (15), with each score from 1 to 5.

| Design | Data safety | Simplicity | Testability | Compatibility | Weighted total / 100 |
|---|---:|---:|---:|---:|---:|
| A. Preflight values, alter quantity in place, rebuild named marketplace FKs, and add version-gated checks | 5 | 4 | 5 | 4 | 92 |
| B. Add a parallel decimal column, copy values, then swap columns and rebuild all dependent code | 4 | 2 | 4 | 4 | 70 |
| C. Change only fresh-install DDL and leave existing databases untouched | 1 | 5 | 1 | 1 | 40 |

**Winner: A.** The food table has no quantity-dependent foreign keys, so a
bounded preflight followed by an in-place decimal conversion is the smallest
data-preserving migration. Named, idempotent FK/check helpers can repair
existing schemas while preserving fresh-install behavior.

**Rejected:** B adds a risky multi-step column swap without an application
compatibility need. C leaves deployed databases with binary floating-point
quantities and cascading marketplace deletes.
