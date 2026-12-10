package zuse

/** 文の処理結果。 */
enum Aktion:
  /** Wissen へ登録済み（出力なし） */
  case Registriert
  case Frage(qlf: Qlf, wh: Option[Wh], lokal: Vector[Fakt])
  case Kommando(befehl: Befehl)

/** QLF → Horn 節への変換（量化・個体化・規則形成）と Wissen への登録。 */
object Semantik:
  type E[A] = Either[Fehler, A]

  /** 文を処理する。叙述文・規則文は成功したときだけ Wissen を更新する。疑問文は Wissen を変更しない
    * （直前の読み letzteLesarten の記録のみ）。
    */
  def verarbeite(satz: Satz, zeile: String, wissen: Wissen): E[Aktion] = satz match
    case Satz.Kommando(b) => Right(Aktion.Kommando(b))

    case Satz.Frage(wh, clause) =>
      Makro.expandClause(Kontext.neu(wissen, Modus.Frage), clause, wh).map { case (sem, ctx) =>
        wissen.letzteLesarten = Some(sem.qlf.lesarten)
        Aktion.Frage(sem.qlf, wh, ctx.lokalFakt)
      }

    case Satz.Deklarativ(List(neben, haupt)) if neben.konj.contains("wenn") =>
      // 条件文 → Horn 規則（後方連鎖）。両節で同じ文脈を共有し、不定名詞句の変数を主節の定名詞句に束縛する。
      for
        (n, c1) <- Makro.expandClause(Kontext.neu(wissen, Modus.Regel), neben, None)
        (h, c2) <- Makro.expandClause(c1, haupt, None)
      yield
        val koerper = n.qlf.quantoren.map(_.restrictor) :+ n.qlf.atom
        wissen.individuenUebernehmen(c2.individuen, c2.zaehler)
        wissen.regelRegistrieren(Regel(h.qlf.atom, koerper, !h.qlf.polaritaet, zeile))
        Aktion.Registriert

    case Satz.Deklarativ(clauses @ (erste :: _ :: _)) if erste.konj.isDefined =>
      // weil/dass: 従属節・主節の内容をすべて事実として順に登録
      clauses.foldLeft(Right(Aktion.Registriert): E[Aktion]) { (acc, clause) =>
        acc.flatMap { _ =>
          Makro.expandClause(Kontext.neu(wissen, Modus.Deklarativ), clause, None).map { case (sem, ctx) =>
            registriereFakten(wissen, sem, ctx)
            wissen.letzteLesarten = Some(sem.qlf.lesarten)
            Aktion.Registriert
          }
        }
      }

    case Satz.Deklarativ(clauses) =>
      clauses.headOption match
        case None => Right(Aktion.Registriert)
        case Some(clause) =>
          Makro.expandClause(Kontext.neu(wissen, Modus.Deklarativ), clause, None).map { case (sem, ctx) =>
            val qs       = sem.qlf.quantoren
            val lesarten = sem.qlf.lesarten
            val hatExists = qs.exists(_.op == QuantorOp.Exists)
            val hatQuant  = qs.exists(_.op != QuantorOp.Exists)
            if hatExists && qs.length > 1 then
              // ∃ と他の量指定子の混在（例: Ein Hund jagt jede Katze.）は読みだけ記録して登録しない
              wissen.individuenUebernehmen(ctx.individuen, ctx.zaehler)
            else if hatQuant then
              // 全称/否定量指定子のみ → 規則
              val negativ = !sem.qlf.polaritaet || qs.exists(_.op == QuantorOp.NotExists)
              wissen.individuenUebernehmen(ctx.individuen, ctx.zaehler)
              wissen.regelRegistrieren(Regel(sem.qlf.atom, qs.map(_.restrictor), negativ, zeile))
            else registriereFakten(wissen, sem, ctx)
            wissen.letzteLesarten = Some(lesarten)
            Aktion.Registriert
          }

  /** 叙述文を事実として登録する。∃ 変数は新規個体（定数）に置き換える。
    * 登録順: 定冠詞の自動個体化による種類事実 → 主事実 → ∃ 導入の種類事実。
    */
  private def registriereFakten(wissen: Wissen, sem: ClauseSem, ctx0: Kontext): Unit =
    val exVars: List[(String, String, Genus)] = sem.qlf.quantoren.filter(_.op == QuantorOp.Exists).flatMap { q =>
      ctx0.lexikon.collectFirst {
        case (k, l) if l.pos == Pos.Nomen && Wissen.sortalPraedikat(k) == q.restrictor.praedikat =>
          (q.variable, k, l.genus.getOrElse(Genus.N))
      }.toList
    }
    val (ctx, subst, exFakten) =
      exVars.foldLeft((ctx0, Subst.leer, Vector.empty[Fakt])) { case ((c, s, fs), (v, key, genus)) =>
        val (id, c2) = c.neuerId(key, genus)
        (c2, s.updated(v, Term.Konst(id)), fs :+ Fakt(Wissen.sortalPraedikat(key), List(id), true, sem.quelle))
      }
    val atom = Subst.applyAtom(subst, sem.qlf.atom)
    val konst = atom.args.collect { case Term.Konst(c) => c }
    val haupt =
      if konst.length == atom.args.length then List(Fakt(atom.praedikat, konst, sem.qlf.polaritaet, sem.quelle)) else Nil
    wissen.individuenUebernehmen(ctx.individuen, ctx.zaehler)
    (ctx.neueFakten ++ haupt ++ exFakten).foreach(wissen.faktRegistrieren)
