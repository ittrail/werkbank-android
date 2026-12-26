package at.ittrail.werkbank.ui

import android.content.res.Resources
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.ProjectChange
import at.ittrail.werkbank.kern.Rights
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.state.give
import at.ittrail.werkbank.state.hide
import at.ittrail.werkbank.state.park
import at.ittrail.werkbank.state.remove
import at.ittrail.werkbank.state.shell
import at.ittrail.werkbank.state.wake
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.parts.Act
import at.ittrail.werkbank.ui.parts.clean

/* Dieselben Menüs in derselben Reihenfolge wie am Desktop. Was nur dort Sinn hat (Explorer, Standardprogramm), fehlt. */

fun sessionActs(store: Store, nav: Nav, res: Resources, s: Session, r: Rights, wide: Boolean): List<Act?> {
  val here = s.live?.here == true; val extern = s.live?.here == false; val w = r.work
  return clean(
    if (wide) Act(res.t("menus.openBeside"), "split") { nav.open(Place.OfSession(s.id), side = true) } else null,
    if (w && s.live == null) Act(res.t("menus.wake"), "play") { nav.open(Place.OfSession(s.id)); store.wake(s.id) } else null,
    if (w && here) Act(res.t("menus.park"), "park") { store.park(listOf(s)) } else null,
    if (w && extern) Act(res.t("menus.bringHere"), "bring") { nav.sheet = Sheet.TakeOver(s.id) } else null,
    if (w && s.attention != null) Act(res.t("menus.markSeen"), "eye") { store.act { seen(s.id) } } else null,
    if (w) Act(res.t("menus.keepAwake"), "keep", checked = s.keep) { store.act { setKeep(s.id, !s.keep) } } else null,
    if (r.plan && s.limit != null) Act(res.t("plan.goOnMenu"), "plans", checked = s.limit?.again != null) { store.act { setGoOn(s.id, s.limit?.again == null) } } else null,
    Unit,
    if (w) Act(res.t("menus.agentSameFolder"), "agents") { nav.sheet = Sheet.NewAgent(s.projectId, s.cwd) } else null,
    if (w) Act(res.t("android.shellSameFolder"), "terminal") { store.shell(nav, s.projectId, s.cwd) } else null,
    Unit,
    if (w) Act(res.t("menus.move"), "connect") { nav.sheet = Sheet.Move(s.id) } else null,
    if (w) Act(res.t("menus.removeFromList"), "trash") { store.hide(s) } else null,
  )
}

fun projectActs(store: Store, nav: Nav, res: Resources, p: Project, r: Rights, wide: Boolean): List<Act?> = clean(
  if (r.work) Act(res.t("menus.newAgent"), "agents") { nav.sheet = Sheet.NewAgent(p.id) } else null,
  if (r.work) Act(res.t("android.openShell"), "terminal") { store.shell(nav, p.id, p.root, title = p.name) } else null,
  if (r.plan) Act(res.t("plan.addMenu"), "plans") { nav.sheet = Sheet.EditPlan(p.id) } else null,
  Act(res.t("menus.openProject"), "board") { nav.open(Place.OfProject(p.id)) },
  if (wide) Act(res.t("menus.openBeside"), "split") { nav.open(Place.OfProject(p.id), side = true) } else null,
  Unit,
  Act(res.t("menus.pin"), "star", checked = p.pinned) { store.act { updateProject(p.id, ProjectChange(pinned = !p.pinned)) } },
  Act(res.t(if (r.work) "menus.editNameColour" else "menus.editColour"), "pen") { nav.sheet = Sheet.EditProject(p.id) },
  Act(res.t("menus.hideProject"), "close") { store.hide(p) },
)

fun assetActs(store: Store, nav: Nav, res: Resources, a: Asset, r: Rights, wide: Boolean, share: () -> Unit, save: () -> Unit): List<Act?> = clean(
  if (r.online) Act(res.t("menus.giveToAgent"), "give") { store.give(nav, a) } else null,
  if (r.online && wide) Act(res.t("menus.openBeside"), "split") { nav.open(Place.OfAsset(a.id), side = true) } else null,
  if (r.online) Act(res.t("app.share"), "send", run = share) else null,
  if (r.online) Act(res.t("android.save"), if (wide) "tablet" else "phone", run = save) else null,
  a.sessionId?.let { s -> Act(res.t("app.toSession"), "agents") { nav.open(Place.OfSession(s)) } },
  Unit,
  if (r.work) Act(res.t(if (a.own) "menus.toBin" else "menus.removeFromList"), "trash", danger = a.own) { store.remove(a) } else null,
)
