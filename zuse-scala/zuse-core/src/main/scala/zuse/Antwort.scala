package zuse

/** 応答。各要素が出力の1行。応答文字列（ドイツ語）はこのファイルに局在させる。 */
final case class Antwort(zeilen: List[String]):
  override def toString: String = zeilen.mkString("\n")

object Antwort:
  val leer: Antwort = Antwort(Nil)
  def eins(zeile: String): Antwort = Antwort(List(zeile))

  // -------------------------------------------------------------------------
  // 文面テーブル（応答・エラー文はすべてここ）
  // -------------------------------------------------------------------------
  object Texte:
    /** ドイツ語引用符 „…" (開き U+201E、閉じ ASCII ")。 */
    def zitat(s: String): String = s"„$s\""

    def objektName(k: Kasus): String = k match
      case Kasus.Nom => "Subjekt"
      case Kasus.Akk => "Akkusativobjekt"
      case Kasus.Dat => "Dativobjekt"

    def unbekanntesWort(wort: String): String =
      s"Ich kenne das Wort ${zitat(wort)} nicht. Definiere es zuerst mit ${zitat(s"Definiere $wort als …")}."
    val verbZweiteStelle: String  = "Das Finite Verb muss an zweiter Stelle stehen."
    val nebensatzVerbEnde: String = "Im Nebensatz steht das Finite Verb am Ende."
    val frageBeginn: String       = "Eine Frage beginnt mit dem Verb oder einem W-Wort."
    def kongruenz(subjekt: String, verbform: String): String =
      s"Das Subjekt ${zitat(subjekt)} und die Verbform ${zitat(verbform)} passen nicht zusammen."
    def valenzFehlt(infinitiv: String, k: Kasus): String =
      s"Das Verb ${zitat(infinitiv)} braucht ein ${objektName(k)}."
    def valenzZuviel(infinitiv: String, k: Kasus): String =
      s"Zum Verb ${zitat(infinitiv)} passt kein ${objektName(k)}."
    def nichtVereinbar(a: String, b: String): String =
      s"Ich kann ${zitat(a)} und ${zitat(b)} nicht zu einer Aussage vereinigen."
    def mehrdeutig(nomen: String, anzahl: Long, plural: String): String =
      val zahl = zahlZuWort(anzahl).getOrElse(anzahl.toString)
      s"Welcher $nomen? Ich kenne $zahl $plural."
    val anapherUnklar: String     = s"Ich weiß, wen du mit ${zitat("er")} meinst."
    val durchNull: String         = "Ich kann nicht durch null teilen."
    val zuGross: String           = "Diese Zahl ist zu groß."
    val zuLangeHerleitung: String = "Diese Frage führt zu einer zu langen Herleitung."

    val nichts: String         = "Nichts."
    val niemand: String        = "Niemand."
    val ja: String             = "Ja."
    val nein: String           = "Nein."
    val jaUndNein: String      = "Ja und nein."
    val weissNicht: String     = "Ich weiß es nicht."
    val ok: String             = "Ok."
    val einverstanden: String  = "Einverstanden."
    val aufWiedersehen: String = "Auf Wiedersehen."
    def jaDenn(grund: String): String   = s"Ja, denn $grund."
    def neinDenn(grund: String): String = s"Nein, denn $grund."
    val grundTrenner: String = ", und "
    val und: String          = "und"
    val ist: String          = "ist"
    val nicht: String        = "nicht"
    val jeder: String        = "jeder"
    val mit: String          = "mit"
    val ding: String         = "Ding"
    val keinBeweis: String   = "kein Beweis"
    def lesarten(standard: String, offen: String): String =
      if standard == offen then s"Standard: $standard" else s"Standard: $standard · Offen: $offen"

    val hilfe: List[String] = List(
      "Berechne <Rechenausdruck>.",
      "Zeig alle Fakten.",
      "Zeig alle Regeln.",
      "Zeig alles über <NP>.",
      "Zeig den Beweis.",
      "Zeig die Lesarten.",
      "Zeig jeden Schritt.",
      "Vergiss alles.",
      "Definiere … als ….",
      "Hilfe.",
      "Ende."
    )

    /** 定冠詞 (der/die/das/den/dem)。 */
    def artikelDefinit(kasus: Kasus, genus: Genus, numerus: Numerus): String =
      numerus match
        case Numerus.Pl =>
          kasus match
            case Kasus.Nom | Kasus.Akk => "die"
            case Kasus.Dat             => "den"
        case Numerus.Sg =>
          (kasus, genus) match
            case (Kasus.Nom, Genus.M) => "der"
            case (Kasus.Nom, Genus.F) => "die"
            case (Kasus.Nom, Genus.N) => "das"
            case (Kasus.Akk, Genus.M) => "den"
            case (Kasus.Akk, Genus.F) => "die"
            case (Kasus.Akk, Genus.N) => "das"
            case (Kasus.Dat, Genus.M) => "dem"
            case (Kasus.Dat, Genus.F) => "der"
            case (Kasus.Dat, Genus.N) => "dem"

    /** 不定冠詞 (ein/eine/einen/einem/einer)。単数のみ。 */
    def artikelIndefinit(kasus: Kasus, genus: Genus): String = (kasus, genus) match
      case (Kasus.Nom, Genus.M) => "ein"
      case (Kasus.Nom, Genus.F) => "eine"
      case (Kasus.Nom, Genus.N) => "ein"
      case (Kasus.Akk, Genus.M) => "einen"
      case (Kasus.Akk, Genus.F) => "eine"
      case (Kasus.Akk, Genus.N) => "ein"
      case (Kasus.Dat, Genus.M) => "einem"
      case (Kasus.Dat, Genus.F) => "einer"
      case (Kasus.Dat, Genus.N) => "einem"
  end Texte

  // -------------------------------------------------------------------------
  // 文字列補助
  // -------------------------------------------------------------------------
  def kleinAnfang(s: String): String =
    if s.isEmpty then s else s.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + s.substring(1)

  def grossAnfang(s: String): String =
    if s.isEmpty then s else s.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + s.substring(1)

  // -------------------------------------------------------------------------
  // 数詞（綴り字 0–9999）
  // -------------------------------------------------------------------------
  private val einheiten: Vector[String] =
    Vector("null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun")

  private def einheitFuer(u: Long): String =
    if u == 1L then "ein" else einheiten.lift(u.toInt).getOrElse("null")

  private def teenWort(z: Long): Option[String] = z match
    case 10L => Some("zehn")
    case 11L => Some("elf")
    case 12L => Some("zwölf")
    case 13L => Some("dreizehn")
    case 14L => Some("vierzehn")
    case 15L => Some("fünfzehn")
    case 16L => Some("sechzehn")
    case 17L => Some("siebzehn")
    case 18L => Some("achtzehn")
    case 19L => Some("neunzehn")
    case _   => None

  private def zehnerWort(z: Long): Option[String] = z match
    case 2L => Some("zwanzig")
    case 3L => Some("dreißig")
    case 4L => Some("vierzig")
    case 5L => Some("fünfzig")
    case 6L => Some("sechzig")
    case 7L => Some("siebzig")
    case 8L => Some("achtzig")
    case 9L => Some("neunzig")
    case _  => None

  /** 0–9999 をドイツ語の綴り字にする（標準合成規則）。範囲外は None。 */
  def zahlZuWort(n: Long): Option[String] =
    if n < 0L || n > 9999L then None
    else if n == 0L then Some("null")
    else
      val t = n / 1000L
      val tausend =
        if t == 0L then "" else if t == 1L then "tausend" else einheitFuer(t) + "tausend"
      val h       = (n / 100L) % 10L
      val hundert = if h > 0L then einheitFuer(h) + "hundert" else ""
      val r       = n % 100L
      val rest: Option[String] =
        if r == 0L then Some("")
        else if r < 10L then einheiten.lift(r.toInt)
        else if r < 20L then teenWort(r)
        else
          val e = r % 10L
          zehnerWort(r / 10L).map(z => if e > 0L then einheitFuer(e) + "und" + z else z)
      rest.map(x => tausend + hundert + x)

  private def morphemWert(w: String): Option[Long] = w match
    case "null"          => Some(0L)
    case "eins" | "ein"  => Some(1L)
    case "zwei"          => Some(2L)
    case "drei"          => Some(3L)
    case "vier"          => Some(4L)
    case "fünf"          => Some(5L)
    case "sechs"         => Some(6L)
    case "sieben"        => Some(7L)
    case "acht"          => Some(8L)
    case "neun"          => Some(9L)
    case "zehn"          => Some(10L)
    case "elf"           => Some(11L)
    case "zwölf"         => Some(12L)
    case "dreizehn"      => Some(13L)
    case "vierzehn"      => Some(14L)
    case "fünfzehn"      => Some(15L)
    case "sechzehn"      => Some(16L)
    case "siebzehn"      => Some(17L)
    case "achtzehn"      => Some(18L)
    case "neunzehn"      => Some(19L)
    case "zwanzig"       => Some(20L)
    case "dreißig"       => Some(30L)
    case "vierzig"       => Some(40L)
    case "fünfzig"       => Some(50L)
    case "sechzig"       => Some(60L)
    case "siebzig"       => Some(70L)
    case "achtzig"       => Some(80L)
    case "neunzig"       => Some(90L)
    case _               => None

  private def istZahlMorphem(w: String): Boolean =
    morphemWert(w).isDefined || w == "hundert" || w == "tausend" || w == "und"

  /** 最長一致で使う語素（長い順、同長は宣言順）。 */
  private val morpheme: List[String] = List(
    "neunzehn", "achtzehn", "siebzehn", "sechzehn", "fünfzehn", "vierzehn", "dreizehn",
    "neunzig", "achtzig", "siebzig", "sechzig", "fünfzig", "vierzig", "dreißig", "zwanzig",
    "hundert", "tausend", "zwölf", "sieben", "sechs", "fünf", "vier", "drei", "zwei", "eins",
    "neun", "acht", "zehn", "elf", "ein", "und", "null"
  ).zipWithIndex.sortBy { case (m, i) => (-m.length, i) }.map(_._1)

  /** 単一の綴り字トークンを語素に分割（最長一致）。 */
  private def splitZahlwort(w: String): Option[List[String]] =
    if w.isEmpty then Some(Nil)
    else
      morpheme.find(m => w.startsWith(m)).flatMap { m =>
        splitZahlwort(w.substring(m.length)).map(m :: _)
      }

  private def istZiffern(s: String): Boolean = s.nonEmpty && s.forall(c => c >= '0' && c <= '9')

  /** 数詞（綴り字・複数語・合成語）を値にする。 */
  def worteZuZahl(worte: List[String]): Option[Long] =
    worteZuGrosszahl(worte).filter(_.isValidLong).map(_.toLong)

  /** 数詞を任意精度で値にする（桁あふれは呼び出し側で E500 に分類）。 */
  private def worteZuGrosszahl(worte: List[String]): Option[BigInt] =
    val zerlegt: Option[List[String]] =
      worte.foldLeft(Option(List.empty[String])) { (acc, w) =>
        if istZiffern(w) then None else acc.flatMap(a => splitZahlwort(w).map(a ++ _))
      }
    zerlegt.flatMap { ms =>
      ms.foldLeft(Option((BigInt(0), BigInt(0)))) { (acc, m) =>
        acc.flatMap { case (total, current) =>
          val basis = if current == BigInt(0) then BigInt(1) else current
          m match
            case "und"     => Some((total, current))
            case "hundert" => Some((total, basis * 100))
            case "tausend" => Some((total + basis * 1000, BigInt(0)))
            case _         => morphemWert(m).map(v => (total, current + v))
        }
      }.map { case (t, c) => t + c }
    }

  /** オーバーフロー検査付きの整数演算（例外を投げず、範囲外は None）。 */
  object Rechnen:
    private def passt(b: BigInt): Option[Long] = if b.isValidLong then Some(b.toLong) else None
    def plus(a: Long, b: Long): Option[Long]  = passt(BigInt(a) + BigInt(b))
    def minus(a: Long, b: Long): Option[Long] = passt(BigInt(a) - BigInt(b))
    def mal(a: Long, b: Long): Option[Long]   = passt(BigInt(a) * BigInt(b))
    def geteilt(a: Long, b: Long): Option[Long] =
      if b == 0L then None else passt(BigInt(a) / BigInt(b))

  // -------------------------------------------------------------------------
  // Belnap 四値応答と denn 根拠文
  // -------------------------------------------------------------------------
  import scala.collection.immutable.TreeSet

  private def gruende(proofs: List[Beweis]): (TreeSet[Int], TreeSet[Int]) =
    proofs.foldLeft((TreeSet.empty[Int], TreeSet.empty[Int])) { case ((f, r), p) => (f ++ p.fakten, r ++ p.regeln) }

  private def nichtSortaleFakten(fakten: TreeSet[Int], wissen: Wissen): List[Fakt] =
    fakten.toList.flatMap(i => wissen.fakten.lift(i).toList).filterNot(wissen.istSortal)

  /** 根拠の個数（種類事実は数えない）。 */
  private def grundzahl(proofs: List[Beweis], wissen: Wissen): Int =
    val (f, r) = gruende(proofs)
    nichtSortaleFakten(f, wissen).length + r.size

  private def ohneSchlusspunkt(s: String): String = s.reverse.dropWhile(_ == '.').reverse

  /** denn 根拠文: 事実（登録文を小文字で開始）＋規則（包括文）を ", und " で接続。 */
  private def dennText(proofs: List[Beweis], wissen: Wissen): String =
    val (f, r) = gruende(proofs)
    val ausFakten = nichtSortaleFakten(f, wissen).map(x => kleinAnfang(ohneSchlusspunkt(x.quelle)))
    val ausRegeln = r.toList.flatMap(i => wissen.regeln.lift(i).toList).map { regel =>
      if regel.negativ then kleinAnfang(ohneSchlusspunkt(regel.quelle)) else regelGenerisch(regel, wissen)
    }
    // 隣接する重複を除く
    val texte = (ausFakten ++ ausRegeln).foldRight(List.empty[String]) { (t, acc) =>
      if acc.headOption.contains(t) then acc else t :: acc
    }
    texte.mkString(Texte.grundTrenner)

  /** 正の規則を包括文に再文する。例: glücklich(X) :- hund(X), knochen(K), hat(X,K)
    * → "jeder Hund mit einem Knochen ist glücklich"。
    */
  private def regelGenerisch(r: Regel, wissen: Wissen): String =
    r.kopf.args.headOption match
      case Some(subj @ Term.Var(_)) =>
        def sortalVon(t: Term): List[(String, Lexem)] =
          r.koerper.filter(b => b.args == List(t)).flatMap(b => wissen.nomenZuPraedikat(b.praedikat).toList)
        val nomen = sortalVon(subj).lastOption.fold(Texte.ding)(_._1)
        val mit = r.koerper.collect { case Atom(_, List(`subj`, other)) => other }.flatMap { other =>
          sortalVon(other).headOption.toList.map { case (k, l) =>
            s" ${Texte.mit} ${Texte.artikelIndefinit(Kasus.Dat, l.genus.getOrElse(Genus.N))} $k"
          }
        }
        val kopf =
          if wissen.istAdjektiv(r.kopf.praedikat) then s" ${Texte.ist} ${r.kopf.praedikat}" else s" ${r.kopf.praedikat}"
        s"${Texte.jeder} $nomen${mit.mkString}$kopf"
      case _ => kleinAnfang(r.quelle)

  def belnapAntwort(pos: List[Beweis], neg: List[Beweis], wissen: Wissen): Antwort =
    (pos.nonEmpty, neg.nonEmpty) match
      case (true, true) =>
        Antwort(List(Texte.jaUndNein, Texte.jaDenn(dennText(pos, wissen)), Texte.neinDenn(dennText(neg, wissen))))
      case (true, false) =>
        if grundzahl(pos, wissen) <= 1 then eins(Texte.ja) else eins(Texte.jaDenn(dennText(pos, wissen)))
      case (false, true)  => eins(Texte.neinDenn(dennText(neg, wissen)))
      case (false, false) => eins(if wissen.offen then Texte.weissNicht else Texte.nein)

  // -------------------------------------------------------------------------
  // 事実・個体のドイツ語再文
  // -------------------------------------------------------------------------
  private def npText(id: String, kasus: Kasus, wissen: Wissen): String =
    wissen.individuen.get(id).fold(id)(i => s"${Texte.artikelDefinit(kasus, i.genus, Numerus.Sg)} ${i.lemma}")

  /** 事実を自然なドイツ語の文にする（既知個体は定冠詞）。 */
  def faktZuSatz(f: Fakt, wissen: Wissen): String =
    f.args match
      case Nil => s"${f.praedikat}."
      case erstes :: rest =>
        val subj = npText(erstes, Kasus.Nom, wissen)
        val kern =
          if rest.isEmpty then
            wissen.nomenZuPraedikat(f.praedikat) match
              case Some((nomen, _)) =>
                val g = wissen.individuen.get(erstes).fold(Genus.N)(_.genus)
                s"$subj ${Texte.ist} ${Texte.artikelIndefinit(Kasus.Nom, g)} $nomen"
              case None =>
                if wissen.istAdjektiv(f.praedikat) then s"$subj ${Texte.ist} ${f.praedikat}" else s"$subj ${f.praedikat}"
          else
            val objekte = wissen.verbLemma(f.praedikat).flatMap(wissen.lexikon.get).toList.flatMap { lexem =>
              val slots = lexem.makro match
                case Some(MacroTyp.PraedikatRahmen(_, s)) => s
                case _                                    => Nil
              rest.zipWithIndex.map { case (arg, i) =>
                npText(arg, slots.lift(i + 1).fold(Kasus.Akk)(_.casus), wissen)
              }
            }
            (s"$subj ${f.praedikat}" :: objekte).mkString(" ")
        grossAnfang(kern + (if f.polaritaet then "" else s" ${Texte.nicht}") + ".")

  /** W 質問への応答。完全文で応答し、複数個体は und で列挙。 */
  def whAntwort(ziel: Atom, pos: List[Beweis], wh: Wh, wissen: Wissen): Antwort =
    val loesungen = pos.flatMap { p =>
      p.subst.get("?wh").toList.collect { case Term.Konst(c) => c }.filter { c =>
        val menschlich =
          wissen.individuen.get(c).flatMap(i => wissen.lexikon.get(i.lemma)).exists(_.menschlich)
        menschlich == wh.menschlich
      }
    }.distinct
    if loesungen.isEmpty then eins(if wh.menschlich then Texte.niemand else Texte.nichts)
    else
      val undTrenner = s" ${Texte.und} "
      def konstText(t: Option[Term], k: Kasus): Option[String] = t.collect { case Term.Konst(c) => npText(c, k, wissen) }
      val teile =
        if wh.casus == Kasus.Nom then
          List(Some(loesungen.map(npText(_, Kasus.Nom, wissen)).mkString(undTrenner)), Some(ziel.praedikat),
            konstText(ziel.args.lift(1), Kasus.Akk))
        else
          List(konstText(ziel.args.headOption, Kasus.Nom), Some(ziel.praedikat),
            Some(loesungen.map(npText(_, wh.casus, wissen)).mkString(undTrenner)))
      eins(grossAnfang(teile.flatten.filter(_.nonEmpty).mkString(" ") + "."))

  /** 証明木の行（Zeig den Beweis. 用）。 */
  def beweisZeilen(proofs: List[Beweis], wissen: Wissen): List[String] =
    if proofs.isEmpty then List(Texte.keinBeweis)
    else
      proofs.flatMap { p =>
        s"|- ${p.ziel}" ::
          (p.fakten.toList.flatMap(i => wissen.fakten.lift(i).toList).map(f => s"   Fakt: ${f.atom}") ++
            p.regeln.toList.flatMap(i => wissen.regeln.lift(i).toList).map(r => s"   Regel: ${r.quelle}"))
      }

  // -------------------------------------------------------------------------
  // 命令文
  // -------------------------------------------------------------------------
  private def oderNichts(zeilen: List[String]): Antwort = if zeilen.isEmpty then eins(Texte.nichts) else Antwort(zeilen)

  def befehlAntwort(b: Befehl, wissen: Wissen): Either[Fehler, Antwort] = b match
    case Befehl.Berechne(worte) => berechne(worte)
    case Befehl.ZeigFakten      => Right(oderNichts(wissen.fakten.toList.map(faktZuSatz(_, wissen))))
    case Befehl.ZeigRegeln      => Right(oderNichts(wissen.regeln.toList.map(_.quelle)))
    case Befehl.ZeigUeber(nps) =>
      for
        np <- nps.headOption.toRight(Fehler.e310("Zeig", "alles", None))
        id <- Makro.referenzId(wissen, np)
      yield oderNichts(wissen.fakten.toList.filter(_.args.contains(id)).map(faktZuSatz(_, wissen)))
    case Befehl.ZeigBeweis   => Right(oderNichts(wissen.letzterBeweis))
    case Befehl.ZeigLesarten => Right(eins(wissen.letzteLesarten.fold(Texte.nichts)(Texte.lesarten.tupled)))
    case Befehl.ZeigSchritt =>
      wissen.trace = !wissen.trace
      Right(eins(Texte.ok))
    case Befehl.VergissAlles =>
      wissen.vergissAlles()
      Right(eins(Texte.ok))
    case Befehl.Definiere(_) => Right(eins(Texte.einverstanden))
    case Befehl.Hilfe        => Right(Antwort(Texte.hilfe))
    case Befehl.Ende         => Right(eins(Texte.aufWiedersehen))

  // -------------------------------------------------------------------------
  // Berechne <式>. 優先度: mal / geteilt durch > plus / minus、左結合、オーバーフロー検査付き
  // -------------------------------------------------------------------------
  private type Schritt = Either[Fehler, (Long, Int)]

  def berechne(worte: List[String]): Either[Fehler, Antwort] =
    val toks = worte.toVector
    ausdruck(toks, 0).flatMap { case (wert, pos) =>
      if pos != toks.length then Left(Fehler.e310("Berechne", toks.lift(pos).getOrElse(""), None))
      else
        zahlZuWort(wert)
          .map(w => eins(grossAnfang(w) + "."))
          .toRight(Fehler.e500ZuGross(None))
    }

  private def zuGross[A](o: Option[A]): Either[Fehler, A] = o.toRight(Fehler.e500ZuGross(None))

  private def ausdruck(toks: Vector[String], pos: Int): Schritt =
    def weiter(wert: Long, p: Int): Schritt = toks.lift(p) match
      case Some("plus")  => term(toks, p + 1).flatMap { case (r, q) => zuGross(Rechnen.plus(wert, r)).flatMap(weiter(_, q)) }
      case Some("minus") => term(toks, p + 1).flatMap { case (r, q) => zuGross(Rechnen.minus(wert, r)).flatMap(weiter(_, q)) }
      case _             => Right((wert, p))
    term(toks, pos).flatMap { case (w, p) => weiter(w, p) }

  private def term(toks: Vector[String], pos: Int): Schritt =
    def weiter(wert: Long, p: Int): Schritt = toks.lift(p) match
      case Some("mal") =>
        faktor(toks, p + 1).flatMap { case (r, q) => zuGross(Rechnen.mal(wert, r)).flatMap(weiter(_, q)) }
      case Some("geteilt") =>
        if !toks.lift(p + 1).contains("durch") then Left(Fehler.e310("geteilt", "durch", None))
        else
          faktor(toks, p + 2).flatMap { case (r, q) =>
            if r == 0L then Left(Fehler.e500DurchNull(None))
            else zuGross(Rechnen.geteilt(wert, r)).flatMap(weiter(_, q))
          }
      case _ => Right((wert, p))
    faktor(toks, pos).flatMap { case (w, p) => weiter(w, p) }

  private def faktor(toks: Vector[String], pos: Int): Schritt =
    toks.lift(pos) match
      case None => Left(Fehler.e310("Berechne", "", None))
      case Some(t) if istZiffern(t) => zuGross(t.toLongOption).map(w => (w, pos + 1))
      case Some(t) if istZahlMorphem(t) =>
        val ende = Iterator.from(pos).find(i => !toks.lift(i).exists(istZahlMorphem)).getOrElse(toks.length)
        worteZuGrosszahl(toks.slice(pos, ende).toList) match
          case None                    => Left(Fehler.e310("Berechne", t, None))
          case Some(b) if b.isValidLong => Right((b.toLong, ende))
          case Some(_)                 => Left(Fehler.e500ZuGross(None))
      case Some(t) => Left(Fehler.e310("Berechne", t, None))
