using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Library;

/// <summary>
/// Diálogo exibido quando o Acesso Rápido já tem 3 jogos (<c>QUICK_ACCESS_FULL</c>)
/// e a pessoa escolhe qual sai para entrar o novo jogo.
/// </summary>
public static class QuickAccessReplaceDialog
{
    public static async Task<string?> PickGameToReplaceAsync(
        XamlRoot xamlRoot,
        string addGameName,
        IReadOnlyList<QuickAccessItem> currentItems)
    {
        if (xamlRoot is null || currentItems.Count == 0)
        {
            return null;
        }

        string? chosenRemoveId = null;

        var dialog = new ContentDialog
        {
            XamlRoot = xamlRoot,
            Title = Strings.Tr("Limite de 3 jogos"),
            CloseButtonText = Strings.Tr("Cancelar"),
            DefaultButton = ContentDialogButton.Close,
            Background = (Brush)Application.Current.Resources["SurfaceBrush"],
            Foreground = (Brush)Application.Current.Resources["TextPrimaryBrush"],
        };

        var body = new StackPanel
        {
            Spacing = 12,
            MinWidth = 360,
        };

        body.Children.Add(new TextBlock
        {
            Text = Strings.Format("Escolha qual sai para entrar {0}:", addGameName),
            Foreground = (Brush)Application.Current.Resources["TextSecondaryBrush"],
            FontSize = 14,
            TextWrapping = TextWrapping.Wrap,
        });

        var list = new StackPanel { Spacing = 8 };
        foreach (var item in currentItems)
        {
            var row = new Grid
            {
                ColumnSpacing = 12,
                MinHeight = 48,
            };
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            var thumb = GameCoverFactory.CreateThumbnailBox(36, 48, item.CoverPath, item.Name, decodeWidth: 72);
            Grid.SetColumn(thumb, 0);
            row.Children.Add(thumb);

            var title = new TextBlock
            {
                Text = item.Name,
                FontFamily = (FontFamily)Application.Current.Resources["BodySemiBoldFont"],
                FontWeight = Microsoft.UI.Text.FontWeights.Normal,
                FontSize = 14,
                Foreground = (Brush)Application.Current.Resources["TextPrimaryBrush"],
                VerticalAlignment = VerticalAlignment.Center,
                TextTrimming = TextTrimming.CharacterEllipsis,
            };
            Grid.SetColumn(title, 1);
            row.Children.Add(title);

            var actionLabel = new TextBlock
            {
                Text = Strings.Tr("Substituir"),
                FontFamily = (FontFamily)Application.Current.Resources["BodySemiBoldFont"],
                FontWeight = Microsoft.UI.Text.FontWeights.Normal,
                FontSize = 13,
                Foreground = (Brush)Application.Current.Resources["PurpleLightBrush"],
                VerticalAlignment = VerticalAlignment.Center,
            };
            Grid.SetColumn(actionLabel, 2);
            row.Children.Add(actionLabel);

            var button = new Button
            {
                MinHeight = 56,
                Padding = new Thickness(12, 8, 14, 8),
                CornerRadius = new CornerRadius(12),
                BorderThickness = new Thickness(0),
                Background = (Brush)Application.Current.Resources["PanelBrush"],
                HorizontalAlignment = HorizontalAlignment.Stretch,
                HorizontalContentAlignment = HorizontalAlignment.Stretch,
                UseSystemFocusVisuals = true,
                Content = row,
            };
            AutomationProperties.SetName(button, Strings.Format("Substituir {0}", item.Name));

            var removeId = item.GameId;
            button.Click += (_, _) =>
            {
                chosenRemoveId = removeId;
                dialog.Hide();
            };

            list.Children.Add(button);
        }

        body.Children.Add(list);
        dialog.Content = body;

        await dialog.ShowAsync();
        return chosenRemoveId;
    }
}
