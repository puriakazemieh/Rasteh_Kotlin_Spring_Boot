package com.kazemieh.rasteh.support

import com.kazemieh.rasteh.identity.authorization.AuthorizationService
import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.shared.error.ConflictException
import com.kazemieh.rasteh.shared.error.NotFoundException
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime
import java.util.UUID

data class SupportTicket(val id: UUID, val subject: String, val status: String, val updatedAt: OffsetDateTime)
data class SupportMessage(val id: Long, val sender: String, val body: String, val sentAt: OffsetDateTime)
data class SupportThread(val ticket: SupportTicket, val messages: List<SupportMessage>)
data class OpenTicket(val id: UUID, val subject: String, val body: String)
data class ReplyTicket(val requestId: UUID, val body: String)

@Service
class SupportTickets(private val jdbc: JdbcTemplate, private val authorization: AuthorizationService) {
    private val ticketRow = RowMapper { row, _ ->
        SupportTicket(row.getObject("id", UUID::class.java), row.getString("subject"), row.getString("status"),
            row.getObject("updated_at", OffsetDateTime::class.java))
    }
    private val messageRow = RowMapper { row, _ ->
        SupportMessage(row.getLong("id"), row.getString("sender"), row.getString("body"),
            row.getObject("sent_at", OffsetDateTime::class.java))
    }

    @Transactional(readOnly = true)
    fun list(actor: Long, staff: Boolean, offset: Int): List<SupportTicket> {
        if (offset < 0) throw BadRequestException("Invalid ticket offset", "INVALID_TICKET")
        if (staff) {
            authorization.require(actor, Capability.SUPPORT_TICKETS)
            return jdbc.query("select * from support_tickets order by updated_at desc, id limit 30 offset ?", ticketRow, offset)
        }
        return jdbc.query("select * from support_tickets where owner_id = ? order by updated_at desc, id limit 30 offset ?",
            ticketRow, actor, offset)
    }

    @Transactional(readOnly = true)
    fun detail(actor: Long, staff: Boolean, id: UUID): SupportThread =
        thread(ticket(actor, staff, id, lock = false))

    @Transactional
    fun open(actor: Long, request: OpenTicket): SupportThread {
        val subject = text(request.subject, 120)
        val body = text(request.body, 3000)
        jdbc.update("""insert into support_tickets(id, owner_id, subject, status) values (?, ?, ?, 'AWAITING_SUPPORT')
            on conflict (id) do nothing""", request.id, actor, subject)
        val ticket = ticket(actor, false, request.id, lock = true)
        if (ticket.subject != subject) throw conflict()
        add(ticket.id, actor, false, request.id, body)
        return thread(ticket(actor, false, ticket.id, lock = false))
    }

    @Transactional
    fun reply(actor: Long, staff: Boolean, id: UUID, request: ReplyTicket): SupportThread {
        val ticket = ticket(actor, staff, id, lock = true)
        add(ticket.id, actor, staff, request.requestId, text(request.body, 3000))
        return thread(ticket(actor, staff, id, lock = false))
    }

    private fun ticket(actor: Long, staff: Boolean, id: UUID, lock: Boolean): SupportTicket {
        val suffix = if (lock) " for update" else ""
        val rows = if (staff) {
            authorization.require(actor, Capability.SUPPORT_TICKETS)
            jdbc.query("select * from support_tickets where id = ?" + suffix, ticketRow, id)
        } else jdbc.query("select * from support_tickets where id = ? and owner_id = ?" + suffix, ticketRow, id, actor)
        return rows.singleOrNull() ?: throw NotFoundException("Ticket not found", "TICKET_NOT_FOUND")
    }

    private fun thread(ticket: SupportTicket) = SupportThread(ticket, jdbc.query(
        """select id, sender, body, sent_at from support_ticket_messages where ticket_id = ? order by id""",
        messageRow, ticket.id,
    ))

    private fun add(id: UUID, actor: Long, staff: Boolean, key: UUID, body: String) {
        val sender = if (staff) "SUPPORT" else "CUSTOMER"
        val inserted = jdbc.update("""insert into support_ticket_messages(ticket_id, actor_id, request_id, sender, body)
            values (?, ?, ?, ?, ?) on conflict (ticket_id, request_id) do nothing""", id, actor, key, sender, body)
        if (inserted == 0) {
            val existing = jdbc.queryForObject("""select count(*) from support_ticket_messages
                where ticket_id = ? and request_id = ? and actor_id = ? and sender = ? and body = ?""",
                Int::class.javaObjectType, id, key, actor, sender, body)
            if (existing != 1) throw conflict()
            return
        }
        jdbc.update("update support_tickets set status = ?, updated_at = current_timestamp where id = ?",
            if (staff) "ANSWERED" else "AWAITING_SUPPORT", id)
    }

    private fun text(raw: String, limit: Int): String = raw.trim().takeIf { it.length in 1..limit }
        ?: throw BadRequestException("Invalid ticket text", "INVALID_TICKET")

    private fun conflict() = ConflictException("Ticket request has changed", "TICKET_REQUEST_CHANGED")
}

@RestController
@RequestMapping("/api/support/tickets")
class SupportTicketController(private val tickets: SupportTickets) {
    @GetMapping
    fun list(@AuthenticationPrincipal user: UserPrincipal, @RequestParam(defaultValue = "0") offset: Int) =
        tickets.list(user.id, false, offset)

    @PostMapping
    fun open(@AuthenticationPrincipal user: UserPrincipal, @RequestBody request: OpenTicket) = tickets.open(user.id, request)

    @GetMapping("/{id}")
    fun detail(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID) = tickets.detail(user.id, false, id)

    @PostMapping("/{id}/messages")
    fun reply(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID, @RequestBody request: ReplyTicket) =
        tickets.reply(user.id, false, id, request)
}

@RestController
@RequestMapping("/api/admin/support/tickets")
class SupportStaffController(private val tickets: SupportTickets) {
    @GetMapping
    fun list(@AuthenticationPrincipal user: UserPrincipal, @RequestParam(defaultValue = "0") offset: Int) =
        tickets.list(user.id, true, offset)

    @GetMapping("/{id}")
    fun detail(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID) = tickets.detail(user.id, true, id)

    @PostMapping("/{id}/messages")
    fun reply(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID, @RequestBody request: ReplyTicket) =
        tickets.reply(user.id, true, id, request)
}
