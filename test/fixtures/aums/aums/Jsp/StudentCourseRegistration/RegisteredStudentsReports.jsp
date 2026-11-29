<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Fake registration</title>
<style>body{font-family:sans-serif;margin:12px} table{border-collapse:collapse} td,th{padding:4px 6px}</style>
<script>function formSubmit(a){ document.forms[0].submit(); }</script>
</head><body>
<form name="MarksForm" method="post">
<fieldset><div class="grid-stack-item-content" style="position:absolute;top:0;left:0;width:280px;height:44px"><label>Semester <select id="htmlPageTopContainer_selectStep" name="htmlPageTopContainer_selectStep" onchange="formSubmit('UMS-EVAL_REGSTUD_STEPCHANGE_SCREEN')"><option value="0" selected>Select</option><option value="7">1</option><option value="8">2</option><option value="231">Vacation</option></select></label></div></fieldset>
<input type="button" value="Print Report" onclick="sessionStorage.setItem('printClicked', '1')">
</form>
</body></html>
