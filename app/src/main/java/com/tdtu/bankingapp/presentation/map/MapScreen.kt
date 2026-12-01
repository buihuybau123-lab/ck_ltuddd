package com.tdtu.bankingapp.presentation.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.*
import com.google.maps.android.compose.*
import com.tdtu.bankingapp.data.model.Branch
import com.tdtu.bankingapp.presentation.theme.*
import kotlin.math.*

private val mockBranches = listOf(
    Branch("1", "TDTU Banking - Cơ sở Tân Phong (Q.7)", "19 Nguyễn Hữu Thọ, P.Tân Phong, Q.7, TP.HCM", 10.7327, 106.6997),
    Branch("2", "TDTU Banking - Chi nhánh Quận 1", "12 Lê Duẩn, Q.1, TP.HCM", 10.7769, 106.7009),
    Branch("3", "TDTU Banking - Chi nhánh Bình Thạnh", "253 Đinh Tiên Hoàng, Q.Bình Thạnh, TP.HCM", 10.8054, 106.7142),
    Branch("4", "TDTU Banking - Chi nhánh Thủ Đức", "88 Lê Văn Việt, TP.Thủ Đức, TP.HCM", 10.8503, 106.7739),
    Branch("5", "TDTU Banking - Chi nhánh Gò Vấp", "45 Phạm Văn Chiêu, Q.Gò Vấp, TP.HCM", 10.8381, 106.6652),
)

@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var locationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED
        )
    }
    val defaultTdtu = LatLng(10.7327, 106.6997)
    var userLocation by remember { mutableStateOf<LatLng?>(defaultTdtu) }
    var nearestBranch by remember { mutableStateOf<Branch?>(mockBranches.first()) }
    var nearestDistanceKm by remember { mutableDoubleStateOf(0.0) }
    var showBottomSheet by remember { mutableStateOf(false) }
    var selectedBranch by remember { mutableStateOf<Branch?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> locationPermission = granted }

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(defaultTdtu, 13f)
    }

    LaunchedEffect(locationPermission) {
        if (!locationPermission) {
            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    val latLng = LatLng(loc.latitude, loc.longitude)
                    userLocation = latLng
                    cameraPositionState.move(CameraUpdateFactory.newLatLngZoom(latLng, 14f))
                }
            }
        }
    }

    LaunchedEffect(userLocation) {
        userLocation?.let { loc ->
            val best = mockBranches.minByOrNull { branch ->
                haversine(loc.latitude, loc.longitude, branch.lat, branch.lng)
            }
            nearestBranch = best
            if (best != null) {
                nearestDistanceKm = haversine(loc.latitude, loc.longitude, best.lat, best.lng)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bản đồ chi nhánh", color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BankBlue)
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                properties = MapProperties(
                    isMyLocationEnabled = locationPermission,
                    mapType = MapType.NORMAL
                ),
                uiSettings = MapUiSettings(
                    myLocationButtonEnabled = locationPermission,
                    zoomControlsEnabled = true
                ),
                onMyLocationClick = { location ->
                    userLocation = LatLng(location.latitude, location.longitude)
                }
            ) {
                mockBranches.forEach { branch ->
                    val isNearest = branch.branchId == nearestBranch?.branchId
                    Marker(
                        state = MarkerState(LatLng(branch.lat, branch.lng)),
                        title = branch.name,
                        snippet = branch.address,
                        onClick = {
                            selectedBranch = branch
                            showBottomSheet = true
                            false
                        },
                        icon = if (isNearest)
                            BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_BLUE)
                        else
                            BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED)
                    )
                }

                userLocation?.let { userLoc ->
                    nearestBranch?.let { branch ->
                        Polyline(
                            points = listOf(userLoc, LatLng(branch.lat, branch.lng)),
                            color = BankBlue,
                            width = 8f,
                            pattern = listOf(Dash(20f), Gap(10f))
                        )
                    }
                }
            }

            nearestBranch?.let { branch ->
                val walkMinutes = (nearestDistanceKm / 5.0 * 60.0).roundToInt().coerceAtLeast(1)
                Card(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth().padding(16.dp),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.NearMe, null, tint = BankBlue)
                                Spacer(Modifier.width(6.dp))
                                Text("Chi nhánh gần nhất", fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(0.6f))
                            }
                            Text(
                                String.format("%.2f km • ~%d phút đi bộ", nearestDistanceKm, walkMinutes),
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = BankBlue
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(branch.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(branch.address, fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(0.7f))
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    cameraPositionState.move(
                                        CameraUpdateFactory.newLatLngZoom(LatLng(branch.lat, branch.lng), 16f)
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.MyLocation, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Phóng to", fontSize = 12.sp)
                            }
                            Button(
                                onClick = {
                                    val gmmUri = Uri.parse("google.navigation:q=${branch.lat},${branch.lng}&mode=w")
                                    val mapIntent = Intent(Intent.ACTION_VIEW, gmmUri).apply {
                                        setPackage("com.google.android.apps.maps")
                                    }
                                    if (mapIntent.resolveActivity(context.packageManager) != null) {
                                        context.startActivity(mapIntent)
                                    } else {
                                        val webIntent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${branch.lat},${branch.lng}&travelmode=walking")
                                        )
                                        context.startActivity(webIntent)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.DirectionsWalk, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Chỉ đường", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBottomSheet && selectedBranch != null) {
        ModalBottomSheet(onDismissRequest = { showBottomSheet = false }) {
            Column(modifier = Modifier.padding(24.dp).navigationBarsPadding()) {
                Icon(Icons.Default.AccountBalance, null, tint = BankBlue, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(8.dp))
                Text(selectedBranch!!.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocationOn, null, tint = BankRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(selectedBranch!!.address, fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Phone, null, tint = BankGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(selectedBranch!!.phone.ifEmpty { "1800 888 888" }, fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, null, tint = BankGold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(selectedBranch!!.openHours, fontSize = 13.sp)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) *
            cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return r * 2 * atan2(sqrt(a), sqrt(1 - a))
}
