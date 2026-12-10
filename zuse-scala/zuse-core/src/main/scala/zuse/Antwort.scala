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
    val zerlegt: Option[List[String]] =
      worte.foldLeft(Option(List.empty[String])) { (acc, w) =>
        if istZiffern(w) then None else acc.flatMap(a => splitZahlwort(w).map(a ++ _))
      }
    zerlegt.flatMap { ms =>
      ms.foldLeft(Option((0L, 0L))) { (acc, m) =>
        acc.flatMap { case (total, current) =>
          m match
            case "und"     => Some((total, current))
            case "hundert" => Rechnen.mal(if current == 0L then 1L else current, 100L).map(c => (total, c))
            case "tausend" =>
              Rechnen.mal(if current == 0L then 1L else current, 1000L)
                .flatMap(c => Rechnen.plus(total, c))
                .map(t => (t, 0L))
            case _ => morphemWert(m).flatMap(v => Rechnen.plus(current, v)).map(c => (total, c))
        }
      }.flatMap { case (t, c) => Rechnen.plus(t, c) }
    }

  /** オーバーフロー検査付きの整数演算（例外を投げず、範囲外は None）。 */
  object Rechnen:
    private def passt(b: BigInt): Option[Long] = if b.isValidLong then Some(b.toLong) else None
    def plus(a: Long, b: Long): Option[Long]  = passt(BigInt(a) + BigInt(b))
    def minus(a: Long, b: Long): Option[Long] = passt(BigInt(a) - BigInt(b))
    def mal(a: Long, b: Long): Option[Long]   = passt(BigInt(a) * BigInt(b))
    def geteilt(a: Long, b: Long): Option[Long] =
      if b == 0L then None else passt(BigInt(a) / BigInt(b))
