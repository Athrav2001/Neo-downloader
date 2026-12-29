package com.neo.downloader.shared.util.ui.icon

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import com.neo.downloader.resources.icons.NDMIcons
import com.neo.downloader.resources.icons.AppIcon
import com.neo.downloader.shared.util.ui.BaseMyColors
import ir.neo.util.compose.IconSource

object MyIcons : BaseMyColors() {
    override val appIcon = NDMIcons.AppIcon.asIconSource("appIcon", false)

    override val settings = Icons.Outlined.Settings.asIconSource("settings")
    override val flag = Icons.Outlined.Flag.asIconSource("flag")
    override val fast = Icons.Outlined.FlashOn.asIconSource("fast")
    override val search = Icons.Outlined.Search.asIconSource("search")
    override val info = Icons.Outlined.Info.asIconSource("info")
    override val check = Icons.Outlined.Check.asIconSource("check")
    override val link = Icons.Outlined.Link.asIconSource("link")
    override val download = Icons.Outlined.Download.asIconSource("download")
    override val permission = Icons.Outlined.Security.asIconSource("permission")

    override val windowMinimize = Icons.Outlined.Remove.asIconSource("windowMinimize")
    override val windowFloating = Icons.Outlined.OpenInNew.asIconSource("windowFloating")
    override val windowMaximize = Icons.Outlined.CropSquare.asIconSource("windowMaximize")
    override val windowClose = Icons.Outlined.Close.asIconSource("windowClose")

    override val exit = Icons.Outlined.Logout.asIconSource("exit")
    override val edit = Icons.Outlined.Edit.asIconSource("edit")
    override val undo = Icons.Outlined.Undo.asIconSource("undo")

    override val openSource = Icons.Outlined.Code.asIconSource("openSource")
    override val telegram = Icons.Outlined.Send.asIconSource("telegram")
    override val speaker = Icons.Outlined.Campaign.asIconSource("speaker")
    override val group = Icons.Outlined.Group.asIconSource("group")

    override val browserMozillaFirefox = Icons.Outlined.TravelExplore.asIconSource("browserMozillaFirefox")
    override val browserGoogleChrome = Icons.Outlined.Web.asIconSource("browserGoogleChrome")
    override val browserMicrosoftEdge = Icons.Outlined.Public.asIconSource("browserMicrosoftEdge")
    override val browserOpera = Icons.Outlined.Language.asIconSource("browserOpera")

    override val next = Icons.Outlined.NavigateNext.asIconSource("next")
    override val back = Icons.Outlined.NavigateBefore.asIconSource("back")
    override val up = Icons.Outlined.KeyboardArrowUp.asIconSource("up")
    override val down = Icons.Outlined.KeyboardArrowDown.asIconSource("down")

    override val activeCount = Icons.Outlined.List.asIconSource("activeCount")
    override val speed = Icons.Outlined.Speed.asIconSource("speed")

    override val resume = Icons.Outlined.PlayArrow.asIconSource("resume")
    override val pause = Icons.Outlined.Pause.asIconSource("pause")
    override val stop = Icons.Outlined.Stop.asIconSource("stop")

    override val queue = Icons.Outlined.Queue.asIconSource("queue")
    override val queueStart = Icons.Outlined.PlayArrow.asIconSource("queueStart")
    override val queueStop = Icons.Outlined.Pause.asIconSource("queueStop")

    override val remove = Icons.Outlined.Delete.asIconSource("remove")
    override val clear = Icons.Outlined.Clear.asIconSource("clear")
    override val add = Icons.Outlined.Add.asIconSource("add")
    override val minus = Icons.Outlined.Remove.asIconSource("minus")
    override val paste = Icons.Outlined.ContentPaste.asIconSource("paste")

    override val copy = Icons.Outlined.ContentCopy.asIconSource("copy")
    override val refresh = Icons.Outlined.Refresh.asIconSource("refresh")
    override val editFolder = Icons.Outlined.Folder.asIconSource("editFolder")

    override val share = Icons.Outlined.Share.asIconSource("share")
    override val file = Icons.Outlined.Description.asIconSource("file")
    override val folder = Icons.Outlined.Folder.asIconSource("folder")

    override val fileOpen = file
    override val folderOpen = folder
    override val pictureFile = Icons.Outlined.Image.asIconSource("fileOpen")
    override val musicFile = Icons.Outlined.Audiotrack.asIconSource("folderOpen")
    override val zipFile = Icons.Outlined.FolderZip.asIconSource("pictureFile")
    override val videoFile = Icons.Outlined.Movie.asIconSource("musicFile")
    override val applicationFile = Icons.Outlined.Android.asIconSource("zipFile")
    override val documentFile = Icons.Outlined.Article.asIconSource("videoFile")
    override val otherFile = Icons.Outlined.Description.asIconSource("applicationFile")

    override val lock = Icons.Outlined.Lock.asIconSource("lock")
    override val question = Icons.Outlined.Help.asIconSource("question")

    override val grip = Icons.Outlined.DragIndicator.asIconSource("grip")
    override val sortUp = Icons.Outlined.ArrowUpward.asIconSource("sortUp")
    override val sortDown = Icons.Outlined.ArrowDownward.asIconSource("sortDown")
    override val verticalDirection = Icons.Outlined.SwapVert.asIconSource("verticalDirection")

    override val browserIntegration = Icons.Outlined.Public.asIconSource("browserIntegration")
    override val appearance = Icons.Outlined.Palette.asIconSource("appearance")
    override val downloadEngine = Icons.Outlined.Download.asIconSource("downloadEngine")
    override val network = Icons.Outlined.Wifi.asIconSource("network")
    override val language = Icons.Outlined.Language.asIconSource("language")

    override val externalLink = Icons.Outlined.OpenInNew.asIconSource("externalLink")
    override val earth = Icons.Outlined.Public.asIconSource("earth")
    override val hearth = Icons.Outlined.Favorite.asIconSource("hearth")
    override val dragAndDrop = Icons.Outlined.OpenWith.asIconSource("dragAndDrop")


    override val selectAll = Icons.Outlined.SelectAll.asIconSource("selectAll")
    override val selectInside = Icons.Outlined.CenterFocusStrong.asIconSource("selectInside")
    override val selectInvert = Icons.Outlined.CompareArrows.asIconSource("selectInvert")

    override val menu = Icons.Outlined.Menu.asIconSource("menu")

    override val close: IconSource = Icons.Outlined.Close.asIconSource("close")

    override val data: IconSource = Icons.Outlined.Storage.asIconSource("data")
    override val alphabet: IconSource = Icons.Outlined.SortByAlpha.asIconSource("alphabet")
    override val clock: IconSource = Icons.Outlined.Schedule.asIconSource("clock")
}
