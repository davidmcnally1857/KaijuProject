package com.example.godzillacollection

import android.R
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import java.net.URL
import com.example.godzillacollection.ui.theme.GodzillaCollectionTheme
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.net.HttpURLConnection


data class Film(val id: Int, val name: String, val releaseYear: Int, val era: String)

suspend fun fetchFilms(): List<Film> = withContext(Dispatchers.IO) {
    val text = URL("$BASE_URL/learn/list_films.php").readText()
    val array = JSONArray(text);
    (0 until array.length()).map { i -> val obj = array.getJSONObject(i)
        Film(obj.getInt("id"), obj.getString("name"), obj.getInt("release_year"), obj.getString("era")) }


}


suspend fun checkDisc(barcode: String): String = withContext(Dispatchers.IO)
{
    val encoded = URLEncoder.encode(barcode, "UTF-8")
    val text = URL("$BASE_URL/learn/check_disc.php?barcode=$encoded").readText()
    val json = JSONObject(text)

    if (!json.getBoolean("exists")) {
        return@withContext "Not in your collection"

    }

    val disc = json.getJSONObject("disc")
    val films = disc.getJSONArray("films")
    val titles = (0 until films.length()).map { films.getJSONObject(it).getString("name") }
    "In your collection: ${disc.getString("edition")}\nFilms: ${
        titles.joinToString  (",") }"
    
}


suspend fun addDisc(barcode: String, edition:String, distributor: String, region: String, filmIds: List<Int>
): String = withContext(Dispatchers.IO) {

    val body = JSONObject()
    body.put("barcode", barcode)
    body.put("edition", edition)
    body.put("distributor", distributor)
    body.put("region", region)
    body.put("film_ids", JSONArray(filmIds) )

    val connection = URL("$BASE_URL/learn/add_disc.php").openConnection() as HttpURLConnection
    connection.requestMethod = "POST"
    connection.setRequestProperty("Content-Type", "application/json")
    connection.doOutput = true;

    connection.outputStream.use {it.write(body.toString().toByteArray())}

    val status = connection.responseCode
    val stream = if(status  in 200..299) connection.inputStream else connection.errorStream
    val text = stream.bufferedReader().readText()
    connection.disconnect()

    val message = JSONObject(text).optString("message", "")
    when(status) {
        201 -> "Disc added to your collection"
        409 -> "You already own this disc"
        400 -> "Couldn't add disc:$message"
        else -> "Server error ($status): $message"

    }


}

const val BASE_URL = "http://192.168.1.5";

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {GodzillaCollectionTheme { FilmListScreen() }}


    }

}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmListScreen() {

    var showAddForm by remember { mutableStateOf(false) }
    var edition by remember { mutableStateOf("") }
    var distributor by remember { mutableStateOf("") }
    var region by remember { mutableStateOf("") }
    var selectedFilmIds by remember { mutableStateOf(setOf<Int>())}
    val context = LocalContext.current;
    var barcode by remember { mutableStateOf("") }
    var checkResult by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var films by remember { mutableStateOf<List<Film>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    fun runCheck(){

                    scope.launch {
                checkResult = try {
                    checkDisc(barcode)
                } catch (e: Exception) {
                    "Error : $e"
                }
            }
    }

    fun startScan(){

        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(
            Barcode.FORMAT_EAN_13, Barcode.FORMAT_UPC_A,
            Barcode.FORMAT_UPC_E
        ).enableAutoZoom().build()

        val scanner = GmsBarcodeScanning.getClient(context, options)

        scanner.startScan().addOnSuccessListener { result ->
            barcode = result.rawValue ?: ""
            scope.launch {
                checkResult = try {
                    checkDisc(barcode)
                } catch (e: Exception) {
                    "Error: $e"
                }
            }
        }

            .addOnFailureListener { e ->
                checkResult = "Scan failed: $e"
            }




    }


    LaunchedEffect(Unit) {

        delay(2000)

        try {

            films = fetchFilms()
        } catch (e: Exception) {
            error = e.message;
        }
        loading = false
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Kaiju Collection") },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.primary,
                titleContentColor = MaterialTheme.colorScheme.onPrimary
            )
            )

    },
        snackbarHost = { SnackbarHost(snackbarHostState)}
    ) { innerPadding ->
        Column(Modifier.padding(innerPadding).padding(16.dp)) {


            OutlinedTextField(
                value = barcode,
                onValueChange = { barcode = it.filter(Char::isDigit) },
                label = { Text("Barcode") },
                placeholder = {Text ("e.g 505389008899")},
                supportingText = {Text ("Type a barcode and press search, or tap the scanner")},
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon =  {
                    Icon(Icons.Default.QrCode, contentDescription = null )
            },
                trailingIcon = {
                    if (barcode.isNotEmpty()) {

                        IconButton(onClick = {
                            barcode = ""
                            checkResult = null
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear Barcode")
                        }
                    }
                        else {
                            IconButton(onClick = { startScan()}) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Barcode")
                            }
                        }

}

            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 8.dp)
            ) {

                Button(onClick = {
                    scope.launch {
                        checkResult = try {
                            checkDisc(barcode)
                        } catch (e: Exception) {
                            "Error : $e"
                        }

                        checkResult?.let { snackbarHostState.showSnackbar(it)}
                    }

                },
                    modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Check Disk", fontSize = 16.sp) }


                }

            if(checkResult == "Not in your collection" && !showAddForm) {
                Button(onClick = {showAddForm = true} ) {
                    Text("Add this disc")
                }
            }



            if (error != null) {
                Text("Error: $error")
            }

            if(loading) {
                CircularProgressIndicator(Modifier.padding(16.dp))
            }

            if(showAddForm) {
                Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {}
                  Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                      Text("Add disk $barcode", style = MaterialTheme.typography.titleMedium)

                      OutlinedTextField(
                          value = edition,
                          onValueChange = { edition = it},
                          label = { Text("Edition") },
                          modifier = Modifier.fillMaxWidth()

                      )

                      OutlinedTextField(
                          value = distributor,
                          onValueChange = { distributor = it},
                          label = {Text("Distributer")},
                          modifier = Modifier.fillMaxWidth()
                      )

                      OutlinedTextField(
                          value = region,
                          onValueChange = { region = it},
                          label = { Text("Region")},
                          modifier = Modifier.fillMaxWidth()
                      )

                      Text(
                          "Films on this disc",
                          style = MaterialTheme.typography.titleSmall,
                          modifier = Modifier.padding(top = 12.dp)
                      )

                      films.forEach { film ->
                          Row(verticalAlignment = Alignment.CenterVertically){
                              Checkbox(
                                  checked = film.id in selectedFilmIds,
                                  onCheckedChange = { checked ->
                                      selectedFilmIds =
                                          if(checked) selectedFilmIds + film.id
                                          else selectedFilmIds - film.id
                                  }
                              )
                              Text("${film.name}(${film.releaseYear})")
                          }
                      }
                      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          Button(
                              enabled = selectedFilmIds.isNotEmpty(),
                              onClick = {
                                  scope.launch {
                                      checkResult = try {
                                          addDisc(barcode, edition, distributor, region, selectedFilmIds.toList())
                                      } catch(e: Exception) {
                                          "Error: $e"
                                      }

                                      showAddForm = false


                                  }
                              }
                          ){ Text("Save")}

                          OutlinedButton(onClick = {showAddForm = false}) {
                              Text("Cancel")
                          }

                      }


                  }

            }
if(!showAddForm){

    Spacer(Modifier.height(24.dp))

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "Your collection",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold
        )

        Text(
            text = " · ${films.size} films",
            fontSize = 18.sp,
            color = Color(0xFF4A5446)
        )
    }

    Spacer(Modifier.height(8.dp))

            LazyColumn() {

                items(films) { film ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(film.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${film.releaseYear} · ${film.era} era",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                }
            }
        }
    }}
}


