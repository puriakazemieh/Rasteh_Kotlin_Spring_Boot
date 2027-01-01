package com.kazemieh.rasteh.exchange

import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.wallet.application.WalletService
import com.kazemieh.rasteh.wallet.persistence.entity.TransactionType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.util.UUID

internal fun uuid(raw: String): UUID = runCatching { UUID.fromString(raw) }.getOrNull()
    ?: throw BadRequestException("Invalid identifier", "INVALID_ID")

@Service
@Transactional
class Classifieds(
    private val db: JdbcTemplate,
    private val policy: ExchangePolicy,
    private val wallet: WalletService,
    @org.springframework.beans.factory.annotation.Value("\${app.wallet.enabled:false}") private val walletEnabled: Boolean,
) {
    private val select = """select a.id,a.title,a.description,a.neighborhood,a.used,a.price,a.state,a.revision,a.views,
        a.submitted_at,a.promoted_until,a.urgent_until,a.expires_at,c.name city,r.label category from personal_ads a
        join cities c on c.id=a.city_id join rastehs r on r.id=a.category_id """
    private val mapper = RowMapper { rs, _ ->
        val until = rs.getObject("promoted_until", OffsetDateTime::class.java)
        Listing(
            rs.getString("id"), rs.getString("title"), rs.getString("description"), rs.getString("category"),
            rs.getString("city"), rs.getString("neighborhood"), rs.getBoolean("used"), rs.getLong("price"),
            rs.getString("state"), rs.getInt("revision"), rs.getLong("views"),
            rs.getObject("submitted_at", OffsetDateTime::class.java).toString(), until?.toString(),
            promotionCost = policy.promotionCost, promotionDays = policy.promotionDays,
            promoted = until?.isAfter(OffsetDateTime.now()) == true,
            urgent = rs.getObject("urgent_until", OffsetDateTime::class.java)?.isAfter(OffsetDateTime.now()) == true,
            expires = rs.getObject("expires_at", OffsetDateTime::class.java)?.toString(),
        )
    }

    fun mine(actor: Long) = db.query(select + "where a.owner_id=? order by a.submitted_at desc", mapper, actor)

    fun browse() = db.query(select + """where a.state='ACTIVE' and a.expires_at>current_timestamp
        order by case when a.promoted_until>current_timestamp then 0 else 1 end,
        a.submitted_at desc limit 100""", mapper)

    fun queue() = db.query(select + """where a.state in ('PENDING','APPEALED','REPORTED')
        order by a.submitted_at limit 200""", mapper)

    private fun owner(id: UUID): Long {
        val ids = db.queryForList("select owner_id from personal_ads where id=? for update", Long::class.javaObjectType, id)
        valid(ids.size == 1)
        return ids.first()
    }

    private fun read(id: UUID) = db.query(select + "where a.id=?", mapper, id).single()

    private fun visible(ad: Listing) = ad.state == "ACTIVE" && ad.expires?.let {
        OffsetDateTime.parse(it).isAfter(OffsetDateTime.now())
    } == true

    private fun illustrated(id: UUID) = read(id).copy(photo = db.queryForObject(
        "select photo from personal_ads where id=?", String::class.java, id))

    private fun ownerDetails(id: UUID): Listing {
        val today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Tehran"))
        val viewCounts = db.query("select viewed_on,hits from ad_daily_views where ad_id=? and viewed_on>=?",
            RowMapper { r, _ -> r.getDate(1).toLocalDate() to r.getLong(2) }, id, today.minusDays(6)).toMap()
        val counts = db.queryForMap("select count(*) messages,count(offer) offers from ad_messages where ad_id=?", id)
        val ad = history(id)
        val choices = buildList<Boost> {
            if (!walletEnabled) return@buildList
            if (visible(ad) && !ad.promoted) add(Boost("TOP", policy.promotionCost, policy.promotionDays))
            if (visible(ad) && !ad.urgent) add(Boost("URGENT", policy.urgentCost, policy.urgentDays))
            if (ad.state == "ACTIVE") add(Boost("EXTEND", policy.extensionCost, policy.extensionDays))
        }
        return ad.copy(mine = true, choices = choices,
            week = (6 downTo 0).map { viewCounts[today.minusDays(it.toLong())] ?: 0L },
            messages = (counts["messages"] as Number).toInt(), offers = (counts["offers"] as Number).toInt(),
            finalPrice = db.queryForObject("select final_price from personal_ads where id=?", Long::class.javaObjectType, id))
    }

    private fun history(id: UUID) = illustrated(id).copy(events = db.query(
        "select * from personal_ad_events where ad_id=? order by revision desc",
        RowMapper { r, _ -> AdEvent(r.getString("action"), r.getString("reason"),
            r.getObject("happened_at", OffsetDateTime::class.java).toString()) }, id,
    ))

    fun detail(actor: Long, id: UUID, moderator: Boolean): Listing {
        if (owner(id) == actor) return ownerDetails(id)
        if (moderator) return history(id)
        val ad = read(id)
        allowed(visible(ad))
        return illustrated(id)
    }

    fun view(actor: Long, id: UUID): Listing {
        if (owner(id) == actor) return ownerDetails(id)
        allowed(visible(read(id)))
        db.update("""insert into ad_daily_views(ad_id,viewed_on,hits) values(?,?,1)
            on conflict(ad_id,viewed_on) do update set hits=ad_daily_views.hits+1""", id,
            java.time.LocalDate.now(java.time.ZoneId.of("Asia/Tehran")))
        valid(db.update("update personal_ads set views=views+1 where id=? and state='ACTIVE'", id) == 1)
        return illustrated(id)
    }

    fun create(actor: Long, input: ListingInput): Listing {
        val id = uuid(input.id)
        valid(input.title.trim().length in 1..120 && input.neighborhood.trim().length in 1..100 &&
            input.description.trim().length in 1..3000 && input.price in 1..999_999_999_999_999L)
        db.queryForObject("select id from users where id=? for update", Long::class.javaObjectType, actor)
        val existing = db.queryForList("select owner_id from personal_ads where id=?", Long::class.javaObjectType, id)
        if (existing.isNotEmpty()) {
            allowed(existing.single() == actor)
            valid(db.queryForObject("""select count(*) from personal_ads where id=? and category_id=? and city_id=?
                and title=? and description=? and neighborhood=? and used=? and price=?""", Int::class.javaObjectType,
                id, input.categoryId, input.cityId, input.title.trim(), input.description.trim(),
                input.neighborhood.trim(), input.used, input.price) == 1)
            return history(id)
        }
        valid(db.update("""insert into personal_ads
            (id,owner_id,category_id,city_id,title,description,neighborhood,used,price,state)
            select ?,?,r.id,c.id,?,?,?,?,?,'PENDING' from cities c cross join rastehs r
            where r.id=? and c.id=? and c.is_active=true""", id, actor, input.title.trim(), input.description.trim(),
            input.neighborhood.trim(), input.used, input.price, input.categoryId, input.cityId) == 1)
        if (input.photo != null) db.update("update personal_ads set photo=? where id=?", listingPhoto(input.photo), id)
        log(id, 0, actor, "SUBMIT", "")
        return history(id)
    }

    private fun log(id: UUID, revision: Int, actor: Long, action: String, reason: String) {
        db.update("insert into personal_ad_events(ad_id,revision,actor_id,action,reason) values(?,?,?,?,?)",
            id, revision, actor, action, reason)
    }

    fun change(actor: Long, id: UUID, command: AdAction, moderator: Boolean): Listing {
        val author = owner(id)
        val own = author == actor
        val ad = read(id)
        val reason = command.reason.orEmpty().trim()
        valid(command.revision == ad.revision && reason.length <= 1000)
        val next = when (command.action) {
            "APPROVE", "REJECT" -> {
                allowed(moderator && !own)
                valid(ad.state in listOf("PENDING", "APPEALED", "REPORTED"))
                valid(command.action == "APPROVE" || reason.isNotEmpty())
                if (command.action == "APPROVE") {
                    db.update("update personal_ads set expires_at=coalesce(expires_at,?) where id=?", OffsetDateTime.now().plusDays(30), id)
                    "ACTIVE"
                } else "REJECTED"
            }
            "EDIT" -> {
                allowed(own)
                valid(ad.state in listOf("ACTIVE", "PENDING", "REJECTED"))
                val title = command.title.orEmpty().trim()
                val body = command.description.orEmpty().trim()
                valid(title.length in 1..120 && body.length in 1..3000 && (command.price ?: 0L) in 1..999_999_999_999_999L)
                db.update("update personal_ads set title=?,description=?,price=? where id=?", title, body, command.price, id)
                "PENDING"
            }
            "APPEAL" -> {
                allowed(own)
                valid(ad.state == "REJECTED" && reason.isNotEmpty())
                "APPEALED"
            }
            "REPORT" -> {
                allowed(!own)
                valid(ad.state == "ACTIVE" && reason.isNotEmpty())
                "REPORTED"
            }
            "CLOSE" -> {
                allowed(own)
                valid(ad.state == "ACTIVE" && reason.isNotEmpty())
                valid(command.finalPrice == null || command.finalPrice in 1..999_999_999_999_999L)
                db.update("update personal_ads set final_price=? where id=?", command.finalPrice, id)
                "CLOSED"
            }
            "PROMOTE" -> {
                allowed(own)
                val choice = ownerDetails(id).choices.find { it.code == (command.boost ?: "TOP") }
                valid(choice != null && choice.cost == command.expectedCost && choice.days == command.expectedDays)
                wallet.addTransaction(actor, (-choice!!.cost).toBigDecimal(), TransactionType.PURCHASE,
                    "ارتقای آگهی", "ad:$id:${ad.revision}")
                val now = OffsetDateTime.now()
                val days = choice.days.toLong()
                when (choice.code) {
                    "TOP" -> db.update("update personal_ads set promoted_until=?,expires_at=greatest(expires_at,?) where id=?",
                        now.plusDays(days), now.plusDays(days), id)
                    "URGENT" -> db.update("update personal_ads set urgent_until=?,expires_at=greatest(expires_at,?) where id=?",
                        now.plusDays(days), now.plusDays(days), id)
                    "EXTEND" -> db.update("update personal_ads set expires_at=? where id=?",
                        maxOf(now, OffsetDateTime.parse(requireNotNull(ad.expires))).plusDays(days), id)
                }
                "ACTIVE"
            }
            else -> throw BadRequestException("Unknown action", "INVALID_ACTION")
        }
        if (command.photo != null && command.action in listOf("APPEAL", "EDIT")) {
            db.update("update personal_ads set photo=? where id=?", listingPhoto(command.photo), id)
        }
        valid(db.update("update personal_ads set state=?,revision=revision+1 where id=? and revision=?",
            next, id, ad.revision) == 1)
        log(id, ad.revision + 1, actor, command.action, reason)
        if (moderator || command.action == "REPORT") {
            val title = when (next) {
                "ACTIVE" -> "آگهی تأیید شد"
                "REJECTED" -> "آگهی نیاز به اصلاح دارد"
                else -> "آگهی در دست بررسی است"
            }
            db.update("insert into notifications(user_id,title,body,read,created_at) values(?,?,?,false,current_timestamp)",
                author, title, ad.title)
        }
        return if (own) ownerDetails(id) else if (moderator) history(id) else read(id)
    }

    fun contacted(actor: Long) = db.query(select + """where exists (
        select 1 from ad_messages m where m.ad_id=a.id and m.buyer_id=?
    ) order by a.submitted_at desc""", mapper, actor).map {
        if (it.state in setOf("ACTIVE", "CLOSED")) it else it.copy(title = "آگهی در دست بررسی", description = "",
            neighborhood = "", price = 0)
    }

    fun messages(actor: Long, id: UUID): List<AdMessage> {
        val mine = owner(id) == actor
        return db.query("""select * from ad_messages where ad_id=? and (? or buyer_id=?) order by sent_at""",
            RowMapper { r, _ ->
                AdMessage(r.getString("id"), r.getLong("buyer_id"), r.getLong("sender_id") == actor,
                    r.getString("body"), r.getObject("offer", Long::class.javaObjectType),
                    r.getObject("sent_at", OffsetDateTime::class.java).toString())
            }, id, mine, actor)
    }

    fun send(actor: Long, id: UUID, request: SendAdMessage): List<AdMessage> {
        val seller = owner(id)
        val thread = if (seller == actor) {
            val buyer = request.thread ?: throw BadRequestException("Missing thread", "INVALID_THREAD")
            allowed(messages(actor, id).any { it.thread == buyer })
            buyer
        } else actor
        val messageId = uuid(request.id)
        valid(request.body.trim().length in 1..1000)
        valid(request.offer == null || (request.offer in 1..999_999_999_999_999L && seller != actor))
        if (messages(actor, id).any { it.id == request.id && it.sentByMe }) return messages(actor, id)
        valid(visible(read(id)))
        db.update("insert into ad_messages(id,ad_id,buyer_id,sender_id,body,offer) values(?,?,?,?,?,?)",
            messageId, id, thread, actor, request.body.trim(), request.offer)
        db.update("insert into notifications(user_id,title,body,read,created_at) values(?,?,?,false,current_timestamp)",
            if (seller == actor) thread else seller, "پیام تازه برای آگهی", read(id).title)
        return messages(actor, id)
    }
}
