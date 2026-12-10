package zuse

import scala.collection.immutable.{TreeMap, TreeSet}
import scala.util.{Try, Using}

/** lexikon.json の手書き読み取り補助。upickle のマクロ派生は使わず ujson.Value を手でたどる。 */
private[zuse] object Json:
  type R[A]     = Either[String, A]
  type Leser[A] = (ujson.Value, String) => R[A]
  type Obj      = TreeMap[String, ujson.Value]

  private def roh(v: ujson.Value, wo: String): R[List[(String, ujson.Value)]] = v match
    case ujson.Obj(m) => Right(m.toList)
    case _            => Left(s"$wo: Objekt erwartet")

  /** オブジェクトを読む。erlaubt にないフィールドは拒否する（deny_unknown_fields 相当）。 */
  def objekt(v: ujson.Value, wo: String, erlaubt: TreeSet[String]): R[Obj] =
    roh(v, wo).flatMap { felder =>
      felder.map(_._1).find(k => !erlaubt.contains(k)) match
        case Some(k) => Left(s"$wo: unbekanntes Feld $k")
        case None    => Right(TreeMap.from(felder))
    }

  /** フィールド検査なしで1つのフィールドを読む（タグ判定用）。 */
  def pflicht[A](v: ujson.Value, wo: String)(key: String, f: Leser[A]): R[A] =
    roh(v, wo).flatMap(fs => feld(TreeMap.from(fs), wo, key)(f))

  def feld[A](o: Obj, wo: String, key: String)(f: Leser[A]): R[A] =
    o.get(key).toRight(s"$wo: Feld $key fehlt").flatMap(x => f(x, s"$wo.$key"))

  def optFeld[A](o: Obj, wo: String, key: String)(f: Leser[A]): R[Option[A]] =
    o.get(key) match
      case None    => Right(None)
      case Some(x) => f(x, s"$wo.$key").map(Some(_))

  def alle[A](xs: List[R[A]]): R[List[A]] =
    xs.foldRight(Right(Nil): R[List[A]]) { (x, acc) => for a <- x; as <- acc yield a :: as }

  val str: Leser[String] = (v, wo) =>
    v match
      case ujson.Str(s) => Right(s)
      case _            => Left(s"$wo: Zeichenkette erwartet")

  val bool: Leser[Boolean] = (v, wo) =>
    v match
      case ujson.Bool(b) => Right(b)
      case _             => Left(s"$wo: Wahrheitswert erwartet")

  val long: Leser[Long] = (v, wo) =>
    v match
      case ujson.Num(d) if d.isWhole && d >= -9.0e15 && d <= 9.0e15 => Right(d.toLong)
      case _                                                       => Left(s"$wo: ganze Zahl erwartet")

  def liste[A](f: Leser[A]): Leser[List[A]] = (v, wo) =>
    Try(upickle.default.read[List[ujson.Value]](v)).toEither.left
      .map(_ => s"$wo: Liste erwartet")
      .flatMap(xs => alle(xs.zipWithIndex.map { case (x, i) => f(x, s"$wo[$i]") }))

  private def aufzaehlung[A](name: String, f: String => Option[A]): Leser[A] = (v, wo) =>
    str(v, wo).flatMap(s => f(s).toRight(s"$wo: unbekannter $name $s"))

  val kasus: Leser[Kasus]     = aufzaehlung("Kasus", Kasus.ausJson)
  val genus: Leser[Genus]     = aufzaehlung("Genus", Genus.ausJson)
  val numerus: Leser[Numerus] = aufzaehlung("Numerus", Numerus.ausJson)
  val pos: Leser[Pos]         = aufzaehlung("Pos", Pos.ausJson)

final case class Konj(sg3: String, pl3: String)
final case class Flex(praes: Konj, praet: Konj)
final case class ValenzSlot(rolle: String, casus: Kasus, praep: Option[String]):
  override def toString: String = s"$rolle:$casus${praep.fold("")(p => s"/$p")}"

enum ArtikelArt:
  case Definit, Indefinit, Universal, Negation

final case class ArtikelLesart(casus: Kasus, genus: Option[Genus], num: Numerus, art: ArtikelArt)

/** 語彙項目。 */
final case class Lexem(
    pos: Pos,
    genus: Option[Genus],
    plural: Option[String],
    menschlich: Boolean,
    flex: Option[Flex],
    valenz: List[ValenzSlot],
    lesarten: List[ArtikelLesart],
    wert: Option[Long],
    casus: Option[Kasus],
    praepKasus: Option[Kasus],
    sub: Boolean,
    makro: Option[MacroTyp]
)

object Lexem:
  def leer(pos: Pos): Lexem = Lexem(pos, None, None, false, None, Nil, Nil, None, None, None, false, None)

type Lexikon = TreeMap[String, Lexem]

object Lexikon:
  import Json.*

  private val lexemFelder = TreeSet(
    "pos", "genus", "plural", "menschlich", "flex", "valenz", "lesarten", "wert", "casus", "praep_kasus", "sub", "makro"
  )

  private val konj: Leser[Konj] = (v, wo) =>
    for
      o <- objekt(v, wo, TreeSet("sg3", "pl3"))
      s <- feld(o, wo, "sg3")(str)
      p <- feld(o, wo, "pl3")(str)
    yield Konj(s, p)

  private val flex: Leser[Flex] = (v, wo) =>
    for
      o  <- objekt(v, wo, TreeSet("praes", "praet"))
      pr <- feld(o, wo, "praes")(konj)
      pt <- feld(o, wo, "praet")(konj)
    yield Flex(pr, pt)

  private val valenzSlot: Leser[ValenzSlot] = (v, wo) =>
    for
      o <- objekt(v, wo, TreeSet("rolle", "casus", "praep"))
      r <- feld(o, wo, "rolle")(str)
      c <- feld(o, wo, "casus")(kasus)
      p <- optFeld(o, wo, "praep")(str)
    yield ValenzSlot(r, c, p)

  private val artikelArt: Leser[ArtikelArt] = (v, wo) =>
    str(v, wo).flatMap {
      case "Definit"   => Right(ArtikelArt.Definit)
      case "Indefinit" => Right(ArtikelArt.Indefinit)
      case "Universal" => Right(ArtikelArt.Universal)
      case "Negation"  => Right(ArtikelArt.Negation)
      case s           => Left(s"$wo: unbekannte Artikelart $s")
    }

  private val artikelLesart: Leser[ArtikelLesart] = (v, wo) =>
    for
      o <- objekt(v, wo, TreeSet("casus", "genus", "num", "art"))
      c <- feld(o, wo, "casus")(kasus)
      g <- optFeld(o, wo, "genus")(genus)
      n <- feld(o, wo, "num")(numerus)
      a <- feld(o, wo, "art")(artikelArt)
    yield ArtikelLesart(c, g, n, a)

  private val lexem: Leser[Lexem] = (v, wo) =>
    for
      o   <- objekt(v, wo, lexemFelder)
      p   <- feld(o, wo, "pos")(pos)
      g   <- optFeld(o, wo, "genus")(genus)
      pl  <- optFeld(o, wo, "plural")(str)
      m   <- optFeld(o, wo, "menschlich")(bool)
      fl  <- optFeld(o, wo, "flex")(flex)
      va  <- optFeld(o, wo, "valenz")(liste(valenzSlot))
      le  <- optFeld(o, wo, "lesarten")(liste(artikelLesart))
      we  <- optFeld(o, wo, "wert")(long)
      c   <- optFeld(o, wo, "casus")(kasus)
      pk  <- optFeld(o, wo, "praep_kasus")(kasus)
      sb  <- optFeld(o, wo, "sub")(bool)
      mk  <- optFeld(o, wo, "makro")(MacroTyp.ausJson)
    yield Lexem(p, g, pl, m.getOrElse(false), fl, va.getOrElse(Nil), le.getOrElse(Nil), we, c, pk, sb.getOrElse(false), mk)

  /** JSON テキストから語彙を読む。 */
  def ausText(text: String): R[Lexikon] =
    Try(ujson.read(text)).toEither.left
      .map(e => s"lexikon.json: kein gültiges JSON (${e.getClass.getSimpleName})")
      .flatMap { v =>
        v match
          case ujson.Obj(m) =>
            alle(m.toList.map { case (k, x) => lexem(x, k).map(k -> _) }).map(TreeMap.from)
          case _ => Left("lexikon.json: Objekt erwartet")
      }

  /** 同梱資産 lexikon.json を読む。 */
  def standard(): R[Lexikon] =
    Option(classOf[Lexem].getResourceAsStream("/lexikon.json"))
      .toRight("lexikon.json nicht gefunden")
      .flatMap { is =>
        Using(is)(s => new String(s.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).toEither.left
          .map(_ => "lexikon.json nicht lesbar")
      }
      .flatMap(ausText)

/** 形態素の読み（1トークンに複数ありうる）。 */
final case class Lesart(
    lemma: String,
    tfs: Tfs,
    surface: String,
    position: Int,
    makro: Option[MacroTyp],
    valenz: List[ValenzSlot],
    wert: Option[Long],
    art: Option[ArtikelLesart],
    plural: Option[String],
    menschlich: Boolean
):
  override def toString: String = s"$surface→$tfs"

/** 辞書引き＋活用表 → レンマと TFS { POS, Kasus, Genus, Numerus, Person, Tempus }。 */
object Morphologie:
  private def ausLexem(lexem: Lexem, lemma: String, surface: String, position: Int): List[Lesart] =
    // 前置詞は支配格 (praep_kasus) を格素性として持つ
    val basis = Tfs.neu(lemma, lexem.pos).copy(genus = lexem.genus, casus = lexem.casus.orElse(lexem.praepKasus))
    if lexem.lesarten.nonEmpty then
      lexem.lesarten.map { l =>
        val t = basis.copy(casus = Some(l.casus), genus = l.genus.orElse(lexem.genus), numerus = Some(l.num))
        Lesart(lemma, t, surface, position, lexem.makro, lexem.valenz, lexem.wert, Some(l), lexem.plural, lexem.menschlich)
      }
    else
      List(
        Lesart(lemma, basis.copy(numerus = Some(Numerus.Sg)), surface, position, lexem.makro, lexem.valenz,
          lexem.wert, None, lexem.plural, lexem.menschlich)
      )

  private def verbForm(lexem: Lexem, lemma: String, tok: Token, tempus: Tempus, num: Numerus): Lesart =
    val t = Tfs.neu(lemma, Pos.Verb).copy(person = Some(Person.P3), tempus = Some(tempus), numerus = Some(num))
    Lesart(lemma, t, tok.text, tok.position, lexem.makro, lexem.valenz, None, None, None, false)

  private def istZiffern(s: String): Boolean = s.nonEmpty && s.forall(c => c >= '0' && c <= '9')

  /** 1トークンの読み候補（重複除去済み・決定的順序）。 */
  def kandidaten(tok: Token, lex: Lexikon): List[Lesart] =
    val zahl: List[Lesart] =
      if istZiffern(tok.text) then
        tok.text.toLongOption.toList.map { w =>
          Lesart(tok.text, Tfs.neu("Zahl", Pos.Zahl).copy(numerus = Some(Numerus.Sg)), tok.text, tok.position,
            None, Nil, Some(w), None, None, false)
        }
      else Nil
    val lower = tok.text.toLowerCase(java.util.Locale.ROOT)
    val direkt = List(tok.text, lower).flatMap(key => lex.get(key).toList.flatMap(l => ausLexem(l, key, tok.text, tok.position)))
    // 活用形・複数形を走査（TreeMap の順で決定的）
    val flektiert = lex.toList.flatMap { case (key, lexem) =>
      val verben =
        if lexem.pos == Pos.Verb then
          lexem.flex.toList.flatMap { f =>
            List(
              (f.praes.sg3, Tempus.Praes, Numerus.Sg),
              (f.praes.pl3, Tempus.Praes, Numerus.Pl),
              (f.praet.sg3, Tempus.Praet, Numerus.Sg),
              (f.praet.pl3, Tempus.Praet, Numerus.Pl)
            ).collect { case (form, t, n) if form == lower => verbForm(lexem, key, tok, t, n) }
          }
        else Nil
      val plural =
        if lexem.pos == Pos.Nomen && lexem.plural.contains(tok.text) then
          List(
            Lesart(key, Tfs.neu(key, Pos.Nomen).copy(genus = lexem.genus, numerus = Some(Numerus.Pl)), tok.text,
              tok.position, lexem.makro, Nil, None, None, lexem.plural, lexem.menschlich)
          )
        else Nil
      verben ++ plural
    }
    val alle = zahl ++ direkt ++ flektiert
    // 重複除去（最初の出現を残す）
    type LeseKey = (String, Option[Kasus], Option[Genus], Option[Numerus], Option[Tempus], Option[ArtikelArt])
    alle
      .foldLeft((List.empty[Lesart], List.empty[LeseKey])) { case ((acc, seen), k) =>
        val key = (k.lemma, k.tfs.casus, k.tfs.genus, k.tfs.numerus, k.tfs.tempus, k.art.map(_.art))
        if seen.contains(key) then (acc, seen) else (k :: acc, key :: seen)
      }
      ._1
      .reverse

  /** トークン列を形態素解析する。未知語は E100。句読点には空の読みを置く。 */
  def analysiere(tokens: List[Token], lex: Lexikon): Either[Fehler, List[List[Lesart]]] =
    tokens
      .foldLeft(Right(Nil): Either[Fehler, List[List[Lesart]]]) { (acc, tok) =>
        acc.flatMap { bisher =>
          if tok.interp then Right(Nil :: bisher)
          else
            kandidaten(tok, lex) match
              case Nil => Left(Fehler.e100(tok.text, Some(tok.position)))
              case ks  => Right(ks :: bisher)
        }
      }
      .map(_.reverse)

  /** トレース用の要約 "Hund→Hund · jagt→jagen"。 */
  def spurText(tokens: List[Token], lesarten: List[List[Lesart]]): String =
    tokens.zip(lesarten).collect { case (t, ls) if !t.interp =>
      s"${t.text}→${ls.headOption.fold("?")(_.lemma)}"
    }.mkString(" · ")
