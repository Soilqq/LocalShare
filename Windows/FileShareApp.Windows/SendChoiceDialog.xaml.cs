using System.Windows;
using System.Windows.Input;

namespace FileShareApp.Windows
{
    public enum SendChoice { None, Files, Folder }

    public partial class SendChoiceDialog : Window
    {
        public SendChoice Choice { get; private set; } = SendChoice.None;

        public SendChoiceDialog()
        {
            InitializeComponent();
            MouseLeftButtonDown += (_, e) => { if (e.ButtonState == MouseButtonState.Pressed) DragMove(); };

            TitleText.Text = Services.Strings.Get("WhatToSend");
            SubtitleText.Text = Services.Strings.Get("WhatToSendHint");
            FileLabel.Text = Services.Strings.Get("File");
            FolderLabel.Text = Services.Strings.Get("Folder");
            CancelBtn.Content = Services.Strings.Get("Cancel");
        }

        private void FileButton_Click(object sender, RoutedEventArgs e)
        {
            Choice = SendChoice.Files;
            DialogResult = true;
        }

        private void FolderButton_Click(object sender, RoutedEventArgs e)
        {
            Choice = SendChoice.Folder;
            DialogResult = true;
        }

        private void Cancel_Click(object sender, RoutedEventArgs e)
        {
            Choice = SendChoice.None;
            DialogResult = false;
        }
    }
}
