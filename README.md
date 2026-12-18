# MMail (Minecraft Mail)

Crossplay mail plugin for **Paper 1.21.6+** (`net.mappleproject.mmail`), supporting Java Edition native **Dialog API**, Bedrock Edition **Floodgate Cumulus Forms**, **Toast notifications**, exact **ItemStack** attachments, **Skript (`.sk`)**, and a **Public Java API**.

## Features
- **Three Mail Channels**:
  - **Player to Player** (`/mail`, `/mail send`): Send text or items (bounded by configurable limits and permissions).
  - **Staff to Player** (`/mailstaff`): Official notices and sanction letters (`requires_ack`) that cannot be deleted before recipient confirmation.
  - **Admin Broadcast** (`/mailadmin`): Mass announcements and item compensations for all registered players (`Template + Claim Ledger` pattern for zero lag).
- **100% Exact Item Preservation**: Uses Paper `ItemStack.serializeAsBytes()` with `data_version` tracking to preserve custom names, lore, attribute modifiers, enchantments, custom textures/models, and third-party plugin NBT/PDC data.
- **Crossplay UI**:
  - **Java Edition**: Paper Dialog API (`PlainMessageDialogBody`, `ItemDialogBody` with native hover tooltips, `DialogInput` forms, `ConfirmationType`, `NoticeType`).
  - **Bedrock Edition**: Floodgate Cumulus (`SimpleForm`, `CustomForm`, `ModalForm`) with legacy color formatting and full item lore readout.
- **Hybrid Toast Notifications**:
  - Tier 1: **PacketEvents** (ephemeral packet toast with zero disk I/O and dynamic titles).
  - Tier 2: **Static Advancement Datapack** (`MMailBootstrap` via Paper `LifecycleEvents.DATAPACK_DISCOVERY`, customizable icon/frame/title/desc in `messages.yml`, zero external dependencies).
  - Tier 3: **ActionBar + Sound** fallback.
- **Fail-Safe & Anti-Exploit**:
  - Withdraw-first + compensating refund when sending items.
  - Atomic SQL claim lock with strict `ABORT_IF_FULL` policy (cancels claim cleanly when inventory is full).
  - MiniMessage tag escaping for regular players, sliding-window rate limiter, hourly item quota, byte-size cap, nested container blocking, and configurable blacklists.

## Commands
| Command | Permission | Description |
| :--- | :--- | :--- |
| `/mail` | `mmail.use` | Open inbox UI |
| `/mail send [player]` | `mmail.send` | Open compose form |
| `/mail send <player> <subject> \| <message> [--hand]` | `mmail.send` | Quick send via chat |
| `/mail sent` | `mmail.use` | View sent mail read/claim status |
| `/mail help` | `mmail.use` | Show command guide |
| `/mailstaff` | `mmail.staff` | Open staff official/sanction panel |
| `/mailstaff send <target> <PUNISHMENT\|NOTICE> <subject> \| <body> [--no-ack]` | `mmail.staff` | Send staff notice via CLI |
| `/mailadmin` | `mmail.admin` | Open admin portal |
| `/mailadmin broadcast <ALL_REGISTERED\|ONLINE_NOW\|ACTIVE_DAYS> <subject> \| <body> [--hand] [--include-future]` | `mmail.admin` | Send mass broadcast |
| `/mailadmin importusers` | `mmail.admin` | Async sync offline player cache into registry |
| `/mailadmin reload` | `mmail.admin` | Reload `config.yml` and `messages.yml` |

## Permissions
- `mmail.use`, `mmail.send`, `mmail.send.item`
- `mmail.limit.slots.<n>`: Override item slot limit per mail (clamped to `hard-cap-slots`)
- `mmail.send.item.bypass.limit`, `mmail.send.item.bypass.blacklist`, `mmail.send.item.bypass.cooldown`, `mmail.send.item.bypass.cost`
- `mmail.send.formatting`: Allow MiniMessage formatting tags in player mail
- `mmail.staff`, `mmail.staff.bypass.self`, `mmail.admin`, `mmail.admin.audit`

## Skript Integration (`.sk`)
When **Skript** is installed, MMail registers native syntax automatically:
```applescript
command /rewardmail <player>:
    permission: op
    trigger:
        send mmail from "EventSystem" to arg-1 with subject "Event Reward" and message "Thank you for participating!" with item player's tool
        send "&aReward mail sent! Current unread count: %unread mmail count of arg-1%" to player

on mmail receive:
    send "&e[Skript] %player% received new mail: %event-string%" to console
```

## Public Java API
Register `MMail` as a `depend` or `softdepend` in your `plugin.yml`, then acquire `MMailAPI`:
```java
MMailAPI api = MMailAPI.get();
if (api != null) {
    MailSendRequest req = MailSendRequest.builder()
            .sender(null, "QuestSystem")
            .recipient(player.getUniqueId())
            .category(MailCategory.ADMIN_COMPENSATION)
            .subject("Quest Reward")
            .body("You completed the daily quest!")
            .addItem(rewardItem)
            .bypassAll()
            .build();
    api.sendMail(req);
}
```

## Placeholders (PlaceholderAPI)
- `%mmail_unread%`
- `%mmail_unclaimed%`
- `%mmail_pending_ack%`
- `%mmail_has_unread%`

## Build from Source
Requirements: **Java 21** and **Maven 3.9+**.
```bash
mvn clean package
```
Output shaded JAR: `target/MMail-1.2.0.jar`.
