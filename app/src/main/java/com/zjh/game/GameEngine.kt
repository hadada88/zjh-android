package com.zjh.game

// MARK: - 花色
enum class Suit(val symbol: String, val red: Boolean) {
    SPADE("♠", false), HEART("♥", true), CLUB("♣", false), DIAMOND("♦", true);
    companion object { val ALL = entries.toTypedArray() }
}

// MARK: - 单张牌
data class Card(val suit: Suit, val rank: Int) {
    val rankText: String get() = when (rank) {
        11 -> "J"; 12 -> "Q"; 13 -> "K"; 14 -> "A"; else -> rank.toString()
    }
}

// MARK: - 牌型
enum class HandType(val value: Int, val cn: String) {
    HIGH(0, "单张"), PAIR(1, "对子"), STRAIGHT(2, "顺子"),
    FLUSH(3, "金花"), STRAIGHT_FLUSH(4, "同花顺"), TRIPLE(5, "豹子");
}

data class HandResult(val type: HandType, val kickers: List<Int>, val cards: List<Card>) {
    val desc: String get() = if (type == HandType.TRIPLE)
        "豹子 ${cards[0].rankText}" else type.cn
}

// MARK: - 牌型判定
object HandEvaluator {
    fun evaluate(cards: List<Card>, a23: Boolean, special235: Boolean): HandResult {
        val ranks = cards.map { it.rank }.sortedDescending()
        val isFlush = cards.all { it.suit == cards[0].suit }

        if (ranks[0] == ranks[1] && ranks[1] == ranks[2])
            return HandResult(HandType.TRIPLE, listOf(ranks[0]), cards)

        val straightHigh: Int? = when {
            ranks[0] - ranks[1] == 1 && ranks[1] - ranks[2] == 1 -> ranks[0]
            a23 && ranks == listOf(14, 3, 2) -> 3
            else -> null
        }

        if (straightHigh != null && isFlush)
            return HandResult(HandType.STRAIGHT_FLUSH, listOf(straightHigh), cards)
        if (straightHigh != null)
            return HandResult(HandType.STRAIGHT, listOf(straightHigh), cards)
        if (isFlush)
            return HandResult(HandType.FLUSH, ranks, cards)
        if (ranks[0] == ranks[1])
            return HandResult(HandType.PAIR, listOf(ranks[0], ranks[2]), cards)
        if (ranks[1] == ranks[2])
            return HandResult(HandType.PAIR, listOf(ranks[1], ranks[0]), cards)
        if (special235 && ranks.toSet() == setOf(2, 3, 5) && !isFlush)
            return HandResult(HandType.TRIPLE, listOf(999), cards)

        return HandResult(HandType.HIGH, ranks, cards)
    }

    /** 1=a胜, -1=b胜, 0=平 */
    fun compare(a: HandResult, b: HandResult): Int {
        if (a.type.value > b.type.value) return 1
        if (a.type.value < b.type.value) return -1
        val n = minOf(a.kickers.size, b.kickers.size)
        for (i in 0 until n) {
            if (a.kickers[i] > b.kickers[i]) return 1
            if (a.kickers[i] < b.kickers[i]) return -1
        }
        return 0
    }
}

// MARK: - 牌堆
class Deck {
    private val cards = mutableListOf<Card>()
    init { reset() }
    fun reset() {
        cards.clear()
        for (s in Suit.ALL) for (r in 2..14) cards.add(Card(s, r))
    }
    fun shuffle() { cards.shuffle() }
    fun deal(): Card = cards.removeAt(cards.size - 1)
}

// MARK: - 玩家
data class Player(
    val name: String, val isHuman: Boolean, var chips: Int = 1000,
    var cards: List<Card> = emptyList(), var currentBet: Int = 0,
    var folded: Boolean = false, var looked: Boolean = false,
    var isBanker: Boolean = false, var isWinner: Boolean = false
)

enum class Phase { WAITING, BETTING, SETTLED }

data class GameConfig(
    var baseBet: Int = 10, var a23: Boolean = true,
    var special235: Boolean = true, var botCount: Int = 2, var startingChips: Int = 1000
)

// MARK: - 游戏引擎
class GameEngine {
    var players = mutableListOf<Player>()
    var phase = Phase.WAITING
    var pot = 0
    var currentBet = 0
    var logs = mutableListOf<String>()
    var message = ""
    var lastResult = ""
    val config = GameConfig()
    private val deck = Deck()
    private val humanIndex: Int get() = players.indexOfFirst { it.isHuman }.let { if (it < 0) 0 else it }

    fun startGame() {
        deck.reset(); deck.shuffle()
        pot = 0; currentBet = config.baseBet; lastResult = ""; logs.clear()

        val list = mutableListOf<Player>()
        list.add(Player("你", true, config.startingChips))
        val names = listOf("阿龙", "小美", "老K", "阿强")
        for (i in 1..config.botCount) list.add(Player(names[(i - 1) % 4], false, config.startingChips))

        val banker = (0 until list.size).random()
        for (i in list.indices) {
            list[i].isBanker = (i == banker)
            list[i].cards = listOf(deck.deal(), deck.deal(), deck.deal())
            list[i].currentBet = config.baseBet
            list[i].folded = false; list[i].looked = false; list[i].isWinner = false
            list[i].chips -= config.baseBet
        }
        pot = config.baseBet * list.size
        players = list
        phase = Phase.BETTING
        addLog("新一局开始，${players[banker].name} 当庄，底注 ${config.baseBet}")
        message = "轮到你操作"

        if (banker != humanIndex) botTurn(after = banker)
    }

    fun look() {
        if (phase != Phase.BETTING) return
        players[humanIndex].looked = true
        addLog("你 看牌"); message = "已看牌，接下来按明注计算"
    }

    fun follow() {
        if (phase != Phase.BETTING) return
        val need = maxOf(0, currentBet - players[humanIndex].currentBet)
        bet(humanIndex, need, "跟注")
        advance()
    }

    fun raise(to: Int) {
        if (phase != Phase.BETTING) return
        val target = maxOf(currentBet * 2, to)
        val need = target - players[humanIndex].currentBet
        currentBet = target
        bet(humanIndex, need, "加注到 $target")
        advance()
    }

    fun fold() {
        if (phase != Phase.BETTING) return
        players[humanIndex].folded = true
        addLog("你 弃牌"); message = "你已弃牌"
        advance()
    }

    fun compare(targetIndex: Int) {
        if (phase != Phase.BETTING || targetIndex >= players.size) return
        val target = players[targetIndex]
        if (target.folded) return
        val me = players[humanIndex]
        bet(humanIndex, currentBet, "比牌")
        val mine = HandEvaluator.evaluate(me.cards, config.a23, config.special235)
        val theirs = HandEvaluator.evaluate(target.cards, config.a23, config.special235)
        if (HandEvaluator.compare(mine, theirs) > 0) {
            target.folded = true
            addLog("比牌：你的 ${mine.desc} 胜 ${target.name}"); message = "比牌获胜！"
        } else {
            players[humanIndex].folded = true
            addLog("比牌：${target.name} 胜，你出局"); message = "比牌失败"
        }
        advance()
    }

    private fun bet(index: Int, amount: Int, action: String) {
        val actual = minOf(amount, players[index].chips)
        players[index].chips -= actual
        players[index].currentBet += actual
        pot += actual
        addLog("${players[index].name} $action $actual")
    }

    private fun activeCount() = players.count { !it.folded }

    private fun advance() {
        if (activeCount() <= 1) { settle(); return }
        var idx = (humanIndex + 1) % players.size
        var guard = 0
        while (players[idx].folded && guard < players.size) { idx = (idx + 1) % players.size; guard++ }
        if (players[idx].isHuman) message = "轮到你操作" else botTurn(after = idx - 1)
    }

    private fun botTurn(after: Int) {
        var idx = (after + 1 + players.size) % players.size
        var steps = 0
        while (steps < players.size * 3) {
            steps++
            if (activeCount() <= 1) { settle(); return }
            if (players[idx].isHuman) { message = "轮到你操作"; return }
            if (!players[idx].folded) botAct(idx)
            idx = (idx + 1) % players.size
        }
    }

    private fun botAct(index: Int) {
        val bot = players[index]
        val r = HandEvaluator.evaluate(bot.cards, config.a23, config.special235)
        val strength = r.type.value / 5.0 + (r.kickers.firstOrNull() ?: 0) / 14.0 * 0.1
        if (strength < 0.25 && (0..1).random() == 0) {
            players[index].folded = true; addLog("${bot.name} 弃牌"); return
        }
        if (strength > 0.6 && (0..1).random() == 1) {
            val target = currentBet * 2
            val need = target - players[index].currentBet
            currentBet = target
            bet(index, need, "加注到 $target")
        } else {
            bet(index, maxOf(0, currentBet - players[index].currentBet), "跟注")
        }
    }

    private fun settle() {
        phase = Phase.SETTLED
        val survivors = players.indices.filter { !players[it].folded }
        if (survivors.isEmpty()) return
        if (survivors.size == 1) {
            val w = survivors[0]
            players[w].isWinner = true; players[w].chips += pot
            lastResult = "${players[w].name} 获胜，赢得 $pot 筹码！"
            addLog(lastResult); pot = 0; return
        }
        var best = survivors[0]
        var bestHand = HandEvaluator.evaluate(players[best].cards, config.a23, config.special235)
        for (idx in survivors.drop(1)) {
            val h = HandEvaluator.evaluate(players[idx].cards, config.a23, config.special235)
            if (HandEvaluator.compare(h, bestHand) > 0) { best = idx; bestHand = h }
        }
        players[best].isWinner = true; players[best].chips += pot
        lastResult = "${players[best].name} 以 ${bestHand.desc} 赢得 $pot 筹码！"
        addLog(lastResult); pot = 0
    }

    private fun addLog(text: String) { logs.add(0, text) }
}
